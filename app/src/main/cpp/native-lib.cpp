/**
 * V-Guard PP-OCRv5 (NCNN) — JNI entry + Det/Rec 管线。
 * 检测后处理与官方 examples/ppocrv5.cpp / ncnn-android-ppocrv5 一致，依赖 OpenCV Mobile（imgproc）。
 */

#include <jni.h>
#include <android/bitmap.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>

#include <cpu.h>
#include <net.h>

#include <opencv2/core.hpp>
#include <opencv2/imgproc.hpp>

#include <algorithm>
#include <cstdio>
#include <string>
#include <vector>

#include "ppocrv5_dict.h"

// OpenCV static libs may reference legacy OpenMP symbol __kmpc_dispatch_deinit,
// while NDK libomp may not provide it. A direct forward to *_fini_* can crash
// if the runtime expects a different ident_t layout. We use a safe no-op shim
// to satisfy linking and avoid crashing in practice.
extern "C" __attribute__((weak)) void __kmpc_dispatch_deinit(void* /* loc */, int /* gtid */)
{
    // no-op
}

namespace {

static const char* kDetParam = "PP_OCRv5_mobile_det.ncnn.param";
static const char* kDetBin = "PP_OCRv5_mobile_det.ncnn.bin";
static const char* kRecParam = "PP_OCRv5_mobile_rec.ncnn.param";
static const char* kRecBin = "PP_OCRv5_mobile_rec.ncnn.bin";

struct Character
{
    int id;
    float prob;
};

struct Object
{
    cv::RotatedRect rrect;
    int orientation;
    float prob;
    std::vector<Character> text;
};

static double contour_score(const cv::Mat& binary, const std::vector<cv::Point>& contour)
{
    cv::Rect rect = cv::boundingRect(contour);
    if (rect.x < 0)
        rect.x = 0;
    if (rect.y < 0)
        rect.y = 0;
    if (rect.x + rect.width > binary.cols)
        rect.width = binary.cols - rect.x;
    if (rect.y + rect.height > binary.rows)
        rect.height = binary.rows - rect.y;

    cv::Mat binROI = binary(rect);

    cv::Mat mask = cv::Mat::zeros(rect.height, rect.width, CV_8U);
    std::vector<cv::Point> roiContour;
    for (size_t i = 0; i < contour.size(); i++)
    {
        cv::Point pt = cv::Point(contour[i].x - rect.x, contour[i].y - rect.y);
        roiContour.push_back(pt);
    }

    std::vector<std::vector<cv::Point>> roiContours = {roiContour};
    cv::fillPoly(mask, roiContours, cv::Scalar(255));

    double score = cv::mean(binROI, mask).val[0];
    return score / 255.f;
}

static cv::Mat get_rotate_crop_image(const cv::Mat& rgb, const Object& object)
{
    const int orientation = object.orientation;
    const float rw = object.rrect.size.width;
    const float rh = object.rrect.size.height;

    const int target_height = 48;
    const float target_width = rh * target_height / rw;

    cv::Mat dst;

    cv::Point2f corners[4];
    object.rrect.points(corners);

    if (orientation == 0)
    {
        std::vector<cv::Point2f> src_pts(3);
        src_pts[0] = corners[0];
        src_pts[1] = corners[1];
        src_pts[2] = corners[3];

        std::vector<cv::Point2f> dst_pts(3);
        dst_pts[0] = cv::Point2f(0, 0);
        dst_pts[1] = cv::Point2f(target_width, 0);
        dst_pts[2] = cv::Point2f(0, target_height);

        cv::Mat tm = cv::getAffineTransform(src_pts, dst_pts);

        cv::warpAffine(rgb, dst, tm, cv::Size((int)target_width, target_height), cv::INTER_LINEAR, cv::BORDER_REPLICATE);
    }
    else
    {
        std::vector<cv::Point2f> src_pts(3);
        src_pts[0] = corners[2];
        src_pts[1] = corners[3];
        src_pts[2] = corners[1];

        std::vector<cv::Point2f> dst_pts(3);
        dst_pts[0] = cv::Point2f(0, 0);
        dst_pts[1] = cv::Point2f(target_width, 0);
        dst_pts[2] = cv::Point2f(0, target_height);

        cv::Mat tm = cv::getAffineTransform(src_pts, dst_pts);

        cv::warpAffine(rgb, dst, tm, cv::Size((int)target_width, target_height), cv::INTER_LINEAR, cv::BORDER_REPLICATE);
    }

    return dst;
}

class PPOCRv5
{
public:
    PPOCRv5() : target_size(640) {}

    int load(AAssetManager* mgr, bool use_fp16, bool use_gpu)
    {
        ppocrv5_det.clear();
        ppocrv5_rec.clear();

        ppocrv5_det.opt.use_fp16_packed = use_fp16;
        ppocrv5_det.opt.use_fp16_storage = use_fp16;
        ppocrv5_det.opt.use_fp16_arithmetic = use_fp16;
#if NCNN_VULKAN
        ppocrv5_det.opt.use_vulkan_compute = false; // CPU fallback to prevent Adreno GPU deadlock with MLC
#endif
        ppocrv5_det.load_param(mgr, kDetParam);
        ppocrv5_det.load_model(mgr, kDetBin);

        ppocrv5_rec.opt.num_threads = 1;

        ppocrv5_rec.opt.use_fp16_packed = use_fp16;
        ppocrv5_rec.opt.use_fp16_storage = use_fp16;
        ppocrv5_rec.opt.use_fp16_arithmetic = use_fp16;
#if NCNN_VULKAN
        ppocrv5_rec.opt.use_vulkan_compute = false; // CPU fallback to prevent Adreno GPU deadlock with MLC
#endif
        ppocrv5_rec.load_param(mgr, kRecParam);
        ppocrv5_rec.load_model(mgr, kRecBin);

        return 0;
    }

    void set_target_size(int _target_size) { target_size = _target_size; }

    int detect(const cv::Mat& rgb, std::vector<Object>& objects)
    {
        cv::setNumThreads(ncnn::get_big_cpu_count());

        int img_w = rgb.cols;
        int img_h = rgb.rows;

        const int target_stride = 32;

        int w = img_w;
        int h = img_h;
        float scale = 1.f;
        if (std::max(w, h) > target_size)
        {
            if (w > h)
            {
                scale = (float)target_size / w;
                w = target_size;
                h = (int)(h * scale);
            }
            else
            {
                scale = (float)target_size / h;
                h = target_size;
                w = (int)(w * scale);
            }
        }

        ncnn::Mat in = ncnn::Mat::from_pixels_resize(rgb.data, ncnn::Mat::PIXEL_RGB2BGR, img_w, img_h, w, h);

        int wpad = (w + target_stride - 1) / target_stride * target_stride - w;
        int hpad = (h + target_stride - 1) / target_stride * target_stride - h;
        ncnn::Mat in_pad;
        ncnn::copy_make_border(in, in_pad, hpad / 2, hpad - hpad / 2, wpad / 2, wpad - wpad / 2, ncnn::BORDER_CONSTANT, 114.f);

        const float mean_vals[3] = {0.485f * 255.f, 0.456f * 255.f, 0.406f * 255.f};
        const float norm_vals[3] = {1 / 0.229f / 255.f, 1 / 0.224f / 255.f, 1 / 0.225f / 255.f};
        in_pad.substract_mean_normalize(mean_vals, norm_vals);

        ncnn::Extractor ex = ppocrv5_det.create_extractor();
        ex.input("in0", in_pad);

        ncnn::Mat out;
        ex.extract("out0", out);

        const float denorm_vals[1] = {255.f};
        out.substract_mean_normalize(0, denorm_vals);

        cv::Mat pred(out.h, out.w, CV_8UC1);
        out.to_pixels(pred.data, ncnn::Mat::PIXEL_GRAY);

        cv::Mat bitmap;
        const float threshold = 0.3f;
        cv::threshold(pred, bitmap, threshold * 255, 255, cv::THRESH_BINARY);

        const float box_thresh = 0.6f;
        const float enlarge_ratio = 1.95f;

        const float min_size = 3 * scale;
        const int max_candidates = 1000;

        std::vector<std::vector<cv::Point>> contours;
        std::vector<cv::Vec4i> hierarchy;

        cv::findContours(bitmap, contours, hierarchy, cv::RETR_LIST, cv::CHAIN_APPROX_SIMPLE);

        contours.resize(std::min(contours.size(), (size_t)max_candidates));

        for (size_t i = 0; i < contours.size(); i++)
        {
            const std::vector<cv::Point>& contour = contours[i];
            if (contour.size() <= 2)
                continue;

            double score = contour_score(pred, contour);
            if (score < box_thresh)
                continue;

            cv::RotatedRect rrect = cv::minAreaRect(contour);

            float rrect_maxwh = std::max(rrect.size.width, rrect.size.height);
            if (rrect_maxwh < min_size)
                continue;

            int orientation = 0;
            if (rrect.angle >= -30 && rrect.angle <= 30 && rrect.size.height > rrect.size.width * 2.7f)
            {
                orientation = 1;
            }
            if ((rrect.angle <= -60 || rrect.angle >= 60) && rrect.size.width > rrect.size.height * 2.7f)
            {
                orientation = 1;
            }

            if (rrect.angle < -30)
            {
                rrect.angle += 180;
            }
            if (orientation == 0 && rrect.angle < 30)
            {
                rrect.angle += 90;
                std::swap(rrect.size.width, rrect.size.height);
            }
            if (orientation == 1 && rrect.angle >= 60)
            {
                rrect.angle -= 90;
                std::swap(rrect.size.width, rrect.size.height);
            }

            rrect.size.height += rrect.size.width * (enlarge_ratio - 1);
            rrect.size.width *= enlarge_ratio;

            rrect.center.x = (rrect.center.x - (wpad / 2)) / scale;
            rrect.center.y = (rrect.center.y - (hpad / 2)) / scale;
            rrect.size.width = (rrect.size.width) / scale;
            rrect.size.height = (rrect.size.height) / scale;

            Object obj;
            obj.rrect = rrect;
            obj.orientation = orientation;
            obj.prob = (float)score;
            objects.push_back(obj);
        }

        return 0;
    }

    int recognize(const cv::Mat& rgb, Object& object)
    {
        cv::setNumThreads(1);

        cv::Mat roi = get_rotate_crop_image(rgb, object);

        ncnn::Mat in = ncnn::Mat::from_pixels(roi.data, ncnn::Mat::PIXEL_RGB2BGR, roi.cols, roi.rows);

        const float mean_vals[3] = {127.5f, 127.5f, 127.5f};
        const float norm_vals[3] = {1.0f / 127.5f, 1.0f / 127.5f, 1.0f / 127.5f};
        in.substract_mean_normalize(mean_vals, norm_vals);

        ncnn::Extractor ex = ppocrv5_rec.create_extractor();
        ex.input("in0", in);

        ncnn::Mat out;
        ex.extract("out0", out);

        int last_token = 0;

        for (int i = 0; i < out.h; i++)
        {
            const float* p = out.row(i);

            int index = 0;
            float max_score = -9999.f;
            for (int j = 0; j < out.w; j++)
            {
                float score = *p++;
                if (score > max_score)
                {
                    max_score = score;
                    index = j;
                }
            }

            if (last_token == index)
                continue;

            last_token = index;

            if (index <= 0)
                continue;

            Character ch;
            ch.id = index - 1;
            ch.prob = max_score;

            object.text.push_back(ch);
        }

        return 0;
    }

    int detect_and_recognize(const cv::Mat& rgb, std::vector<Object>& objects)
    {
        detect(rgb, objects);
        for (size_t i = 0; i < objects.size(); i++)
        {
            recognize(rgb, objects[i]);
        }
        return 0;
    }

protected:
    ncnn::Net ppocrv5_det;
    ncnn::Net ppocrv5_rec;
    int target_size;
};

/** Bitmap -> RGB cv::Mat：显式 lock/unlock，用 ncnn 做 RGBA stride 安全缩放/拷贝。 */
static bool bitmap_to_rgb_mat(JNIEnv* env, jobject bitmap, cv::Mat& out_rgb, std::string& err)
{
    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS)
    {
        err = "AndroidBitmap_getInfo failed";
        return false;
    }
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888)
    {
        err = "Only ANDROID_BITMAP_FORMAT_RGBA_8888 is supported";
        return false;
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS)
    {
        err = "AndroidBitmap_lockPixels failed";
        return false;
    }

    ncnn::Mat nm = ncnn::Mat::from_pixels_resize(
        (const unsigned char*)pixels,
        ncnn::Mat::PIXEL_RGBA2RGB,
        (int)info.width,
        (int)info.height,
        (int)info.stride,
        (int)info.width,
        (int)info.height);

    AndroidBitmap_unlockPixels(env, bitmap);
    pixels = nullptr;

    if (nm.empty())
    {
        err = "ncnn::Mat::from_pixels_resize failed";
        return false;
    }

    out_rgb.create(nm.h, nm.w, CV_8UC3);
    nm.to_pixels(out_rgb.data, ncnn::Mat::PIXEL_RGB);
    return true;
}

static std::string objects_to_text(const std::vector<Object>& objects)
{
    std::string all;
    for (size_t i = 0; i < objects.size(); i++)
    {
        std::string line;
        for (size_t j = 0; j < objects[i].text.size(); j++)
        {
            const Character& ch = objects[i].text[j];
            if (ch.id < 0 || ch.id >= character_dict_size)
            {
                if (!line.empty() && line.back() != ' ')
                    line += ' ';
                continue;
            }
            line += character_dict[ch.id];
        }
        if (!line.empty())
        {
            if (!all.empty())
                all += " | ";
            all += line;
        }
    }
    return all;
}

static jstring utf8_to_jstring(JNIEnv* env, const std::string& utf8)
{
    if (utf8.empty())
        return env->NewStringUTF("");
    jclass cls = env->FindClass("java/lang/String");
    if (!cls)
        return env->NewStringUTF("");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "([BLjava/lang/String;)V");
    if (!ctor)
        return env->NewStringUTF("");
    jbyteArray arr = env->NewByteArray((jsize)utf8.size());
    if (!arr)
        return env->NewStringUTF("");
    env->SetByteArrayRegion(arr, 0, (jsize)utf8.size(), reinterpret_cast<const jbyte*>(utf8.data()));
    jstring enc = env->NewStringUTF("UTF-8");
    if (!enc)
        return env->NewStringUTF("");
    jobject o = env->NewObject(cls, ctor, arr, enc);
    env->DeleteLocalRef(arr);
    env->DeleteLocalRef(enc);
    env->DeleteLocalRef(cls);
    return reinterpret_cast<jstring>(o);
}

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_ai_mlc_mlcchat_VisionCore_detectOCR(JNIEnv* env, jobject /* thiz */, jobject bitmap, jobject assetManager)
{
    if (!bitmap)
    {
        return env->NewStringUTF("");
    }
    if (!assetManager)
    {
        return env->NewStringUTF("ERROR: null AssetManager");
    }

    AAssetManager* mgr = AAssetManager_fromJava(env, assetManager);
    if (!mgr)
    {
        return env->NewStringUTF("ERROR: AAssetManager_fromJava failed");
    }

    cv::Mat rgb;
    std::string conv_err;
    if (!bitmap_to_rgb_mat(env, bitmap, rgb, conv_err))
    {
        std::string msg = std::string("ERROR: ") + conv_err;
        return utf8_to_jstring(env, msg);
    }

    PPOCRv5 ocr;
#if NCNN_VULKAN
    const bool use_gpu = true;
#else
    const bool use_gpu = false;
#endif
    if (ocr.load(mgr, true, use_gpu) != 0)
    {
        return env->NewStringUTF("ERROR: failed to load ncnn models from assets");
    }

    std::vector<Object> objects;
    ocr.detect_and_recognize(rgb, objects);

    std::string text = objects_to_text(objects);
    return utf8_to_jstring(env, text);
}
