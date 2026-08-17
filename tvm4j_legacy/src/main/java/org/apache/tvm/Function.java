package org.apache.tvm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Function extends TVMValue {
    long handle;

    Function(long handle) {
        this.handle = handle;
    }

    public static Function getFunction(final String name) {
        return getGlobalFunc(name, true);
    }

    private static List<String> listGlobalFuncNames() {
        List<String> names = new ArrayList<String>();
        Base.checkCall(Base._LIB.tvmFuncListGlobalNames(names));
        return Collections.unmodifiableList(names);
    }

    private static Function getGlobalFunc(String name, boolean allowMissing) {
        Base.RefLong handle = new Base.RefLong();
        Base.checkCall(Base._LIB.tvmFuncGetGlobal(name, handle));
        if (handle.value != 0) {
            return new Function(handle.value);
        } else {
            if (allowMissing) {
                return null;
            } else {
                throw new IllegalArgumentException("Cannot find global function " + name);
            }
        }
    }

    public interface Callback {
        Object invoke(TVMValue... args);
    }

    public static Object invokeRegisteredCbFunc(Callback cb, TVMValue[] args) {
        try {
            TVMValue[] safeArgs = args;
            if (args != null && args.length > 0 && args[0] != null && !(args[0] instanceof TVMValueString)) {
                String s = null;
                try {
                    s = args[0].asString();
                } catch (Throwable t) {
                }
                if (s == null) {
                    try {
                        byte[] bytes = args[0].asBytes();
                        if (bytes != null) {
                            s = new String(bytes);
                        }
                    } catch (Throwable t) {
                    }
                }
                if (s == null) {
                    s = "";
                }
                safeArgs = args.clone();
                safeArgs[0] = new TVMValueString(s);
            }
            return cb.invoke(safeArgs == null ? new TVMValue[0] : safeArgs);
        } catch (Throwable t) {
            return 0;
        }
    }

    static void pushArgToStack(Object arg) {
        if (arg == null) {
            Base._LIB.tvmFuncPushArgHandle(0, 0);
            return;
        }
        if (arg instanceof Integer) {
            Base._LIB.tvmFuncPushArgLong(((Integer) arg).longValue());
        } else if (arg instanceof Long) {
            Base._LIB.tvmFuncPushArgLong(((Long) arg).longValue());
        } else if (arg instanceof Float) {
            Base._LIB.tvmFuncPushArgDouble(((Float) arg).doubleValue());
        } else if (arg instanceof Double) {
            Base._LIB.tvmFuncPushArgDouble(((Double) arg).doubleValue());
        } else if (arg instanceof String) {
            Base._LIB.tvmFuncPushArgString((String) arg);
        } else if (arg instanceof byte[]) {
            Base._LIB.tvmFuncPushArgBytes((byte[]) arg);
        } else if (arg instanceof TVMValueBytes) {
            Base._LIB.tvmFuncPushArgBytes(((TVMValueBytes) arg).value);
        } else if (arg instanceof TVMValueString) {
            Base._LIB.tvmFuncPushArgString(((TVMValueString) arg).value);
        } else if (arg instanceof TVMValueDouble) {
            Base._LIB.tvmFuncPushArgDouble(((TVMValueDouble) arg).value);
        } else if (arg instanceof TVMValueLong) {
            Base._LIB.tvmFuncPushArgLong(((TVMValueLong) arg).value);
        } else if (arg instanceof TVMValueNull) {
            Base._LIB.tvmFuncPushArgHandle(0, 0);
        } else if (arg instanceof Function) {
            Base._LIB.tvmFuncPushArgHandle(((Function) arg).handle, ArgTypeCode.FUNC_HANDLE);
        } else if (arg instanceof Module) {
            Base._LIB.tvmFuncPushArgHandle(((Module) arg).handle, ArgTypeCode.MODULE_HANDLE);
        } else if (arg instanceof TVMValueHandle) {
            Base._LIB.tvmFuncPushArgHandle(((TVMValueHandle) arg).value, 0);
        } else {
            throw new IllegalArgumentException("Invalid argument: " + arg);
        }
    }

    public static Function convertFunc(Callback cb) {
        Base.RefLong handle = new Base.RefLong();
        Base.checkCall(Base._LIB.tvmFuncCreateFromCFunc(cb, handle));
        return new Function(handle.value);
    }

    public Function pushArg(int arg) {
        Base._LIB.tvmFuncPushArgLong(arg);
        return this;
    }

    public Function pushArg(long arg) {
        Base._LIB.tvmFuncPushArgLong(arg);
        return this;
    }

    public Function pushArg(double arg) {
        Base._LIB.tvmFuncPushArgDouble(arg);
        return this;
    }

    public Function pushArg(String arg) {
        Base._LIB.tvmFuncPushArgString(arg);
        return this;
    }

    public Function pushArg(byte[] arg) {
        Base._LIB.tvmFuncPushArgBytes(arg);
        return this;
    }

    public Function pushArg(Function arg) {
        Base._LIB.tvmFuncPushArgHandle(arg.handle, ArgTypeCode.FUNC_HANDLE);
        return this;
    }

    public Function pushArg(Module arg) {
        Base._LIB.tvmFuncPushArgHandle(arg.handle, ArgTypeCode.MODULE_HANDLE);
        return this;
    }

    public TVMValue invoke() {
        Base.RefTVMValue ret = new Base.RefTVMValue();
        Base.checkCall(Base._LIB.tvmFuncCall(handle, ret));
        return ret.value;
    }

    public void release() {
        if (handle != 0) {
            Base.checkCall(Base._LIB.tvmFuncFree(handle));
            handle = 0;
        }
    }

    @Override
    protected void finalize() throws Throwable {
        release();
        super.finalize();
    }

    @Override
    public long asHandle() {
        return handle;
    }

    @Override
    public Function asFunction() {
        return this;
    }
}
