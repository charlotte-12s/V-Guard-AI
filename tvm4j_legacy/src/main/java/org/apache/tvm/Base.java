package org.apache.tvm;

final class Base {
    static final LibInfo _LIB = new LibInfo();

    static {
        try {
            System.loadLibrary("tvm4j_runtime_packed");
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
        _LIB.nativeLibInit(null);
        Runtime.getRuntime().addShutdownHook(new Thread() {
            @Override
            public void run() {
                _LIB.shutdown();
            }
        });
    }

    static void checkCall(int ret) {
        if (ret != 0) {
            String err = _LIB.tvmGetLastError();
            throw new TVMError(err != null ? err : "TVMError");
        }
    }

    public static class RefLong {
        public long value;
    }

    public static class RefTVMValue {
        public TVMValue value;
    }

    private Base() {
    }
}
