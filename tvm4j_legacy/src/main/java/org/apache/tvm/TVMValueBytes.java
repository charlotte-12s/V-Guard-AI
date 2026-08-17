package org.apache.tvm;

public class TVMValueBytes extends TVMValue {
    public final byte[] value;

    public TVMValueBytes(byte[] value) {
        this.value = value;
    }

    @Override
    public byte[] asBytes() {
        return value;
    }
}
