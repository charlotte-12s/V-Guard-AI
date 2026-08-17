package org.apache.tvm;

public class TVMValueHandle extends TVMValue {
    public final long value;

    public TVMValueHandle(long value) {
        this.value = value;
    }

    @Override
    public long asHandle() {
        return value;
    }
}
