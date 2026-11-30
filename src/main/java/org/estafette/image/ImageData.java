package org.estafette.image;

/** Une image prête à être servie ou envoyée à Facebook. */
public record ImageData(String name, String contentType, byte[] bytes) {

    @Override
    public String toString() {
        return name + " (" + contentType + ", " + bytes.length + " octets)";
    }
}
