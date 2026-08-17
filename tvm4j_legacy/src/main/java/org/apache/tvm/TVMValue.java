package org.apache.tvm;

public class TVMValue {
    public long asLong() {
        throw new IllegalStateException("Not a long");
    }

    public double asDouble() {
        throw new IllegalStateException("Not a double");
    }

    public String asString() {
        throw new IllegalStateException("Not a string");
    }

    public byte[] asBytes() {
        throw new IllegalStateException("Not bytes");
    }

    public long asHandle() {
        throw new IllegalStateException("Not a handle");
    }

    public Function asFunction() {
        return new Function(asHandle());
    }

    public Module asModule() {
        return new Module(asHandle());
    }
}
