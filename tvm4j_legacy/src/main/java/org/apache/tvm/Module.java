package org.apache.tvm;

public class Module extends TVMValue {
    long handle;

    Module(long handle) {
        this.handle = handle;
    }

    public Function getFunction(String name) {
        return getFunction(name, true);
    }

    public Function getFunction(String name, boolean queryImports) {
        Base.RefLong handleRef = new Base.RefLong();
        Base.checkCall(Base._LIB.tvmModGetFunction(handle, name, queryImports ? 1 : 0, handleRef));
        if (handleRef.value == 0) {
            return null;
        }
        return new Function(handleRef.value);
    }

    public void importModule(Module other) {
        Base.checkCall(Base._LIB.tvmModImport(this.handle, other.handle));
    }

    public void release() {
        if (handle != 0) {
            Base.checkCall(Base._LIB.tvmModFree(handle));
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
    public Module asModule() {
        return this;
    }
}
