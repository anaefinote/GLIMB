package com.glmb.processing;

/** The sketch's renderer, as Processing's {@code g}. GLGraphics' renderer (GLIMB-compatible) extends it. */
public class PGraphics extends PImage {

    protected final PSketch parent;

    public PGraphics(PSketch parent) {
        this.parent = parent;
        this.width = parent.width;
        this.height = parent.height;
    }

    public PSketch parent() {
        return parent;
    }
}
