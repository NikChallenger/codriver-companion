package dev.codriver.companion;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

final class LoopbackHttp {
    private LoopbackHttp() { }

    static String readLine(BufferedInputStream input, int limit) throws IOException {
        StringBuilder line = new StringBuilder();
        while (line.length() < limit) {
            int value = input.read();
            if (value < 0) throw new IOException("unexpected end");
            if (value == '\n') return line.toString().replaceFirst("\\r$", "");
            if (value < 32 && value != '\r') throw new IOException("control character");
            line.append((char) value);
        }
        throw new IOException("line too long");
    }

    static void respond(BufferedOutputStream output, String status, String body, String contentType) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.US_ASCII);
        String headers = "HTTP/1.1 " + status + "\r\nContent-Type: " + contentType + "; charset=utf-8\r\n" +
                "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n" +
                "Content-Security-Policy: default-src 'none'\r\nConnection: close\r\n" +
                "Content-Length: " + bytes.length + "\r\n\r\n";
        output.write(headers.getBytes(StandardCharsets.US_ASCII));
        output.write(bytes);
        output.flush();
    }
}
