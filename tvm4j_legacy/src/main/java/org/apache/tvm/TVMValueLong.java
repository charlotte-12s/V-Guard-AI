package org.apache.tvm;

public class TVMValueLong extends TVMValue {
    public final long value;

    public TVMValueLong(long value) {
        this.value = value;
    }

    @Override
    public long asLong() {
        return value;
    }
}
