package org.apache.tvm;

import java.util.List;

class LibInfo {
    native int nativeLibInit(String tvmLibFile);

    native int shutdown();

    native String tvmGetLastError();

    native void tvmFuncPushArgLong(long arg);

    native void tvmFuncPushArgDouble(double arg);

    native void tvmFuncPushArgString(String arg);

    native void tvmFuncPushArgBytes(byte[] arg);

    native void tvmFuncPushArgHandle(long arg, int argTypeCode);

    native int tvmFuncListGlobalNames(List<String> funcNames);

    native int tvmFuncGetGlobal(String name, Base.RefLong handle);

    native int tvmFuncRegisterGlobal(String name, long handle, int override);

    native int tvmFuncCall(long handle, Base.RefTVMValue retVal);

    native int tvmFuncFree(long handle);

    native int tvmFuncCreateFromCFunc(Function.Callback function, Base.RefLong handle);

    native int tvmModGetFunction(long modHandle, String name, int queryImports, Base.RefLong funcHandle);

    native int tvmModImport(long modHandle, long otherModHandle);

    native int tvmModFree(long modHandle);

    native int tvmSynchronize(int deviceType, int deviceId);
}
