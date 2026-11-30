package org.estafette.image;

/** An image ready to be served or sent to Facebook. */
public record ImageData(String name, String contentType, byte[] bytes) {

    @Override
    public String toString() {
        return name + " (" + contentType + ", " + bytes.length + " octets)";
    }
}
