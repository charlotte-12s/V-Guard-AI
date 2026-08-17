package org.apache.tvm;

public class TVMValueString extends TVMValue {
    public final String value;

    public TVMValueString(String value) {
        this.value = value;
    }

    @Override
    public String asString() {
        return value;
    }
}
