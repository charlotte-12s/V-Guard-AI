package org.apache.tvm;

public class TVMValueDouble extends TVMValue {
    public final double value;

    public TVMValueDouble(double value) {
        this.value = value;
    }

    @Override
    public double asDouble() {
        return value;
    }
}
