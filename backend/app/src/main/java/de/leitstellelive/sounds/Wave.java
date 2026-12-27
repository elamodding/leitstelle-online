package de.leitstellelive.sounds;

import de.leitstellelive.core.ApiException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Der Browser wandelt jede Aufnahme in dieses eine Format um. Der Server übernimmt nur die Abtastwerte und schreibt den
 * Kopf neu, so kommt nichts anderes durch.
 *
 * @param data vollständige WAV-Datei
 */
record Wave(byte[] data, double seconds) {

    static final int RATE = 24_000;
    private static final int HEADER = 44;

    static Wave parse(byte[] upload, long maxSeconds) {
        ByteBuffer in = ByteBuffer.wrap(upload).order(ByteOrder.LITTLE_ENDIAN);
        if (upload.length < HEADER || !"RIFF".equals(tag(in, 0)) || !"WAVE".equals(tag(in, 8))) {
            throw unreadable();
        }
        boolean format = false;
        for (int at = 12; at + 8 <= upload.length; ) {
            String tag = tag(in, at);
            int length = in.getInt(at + 4);
            at += 8;
            if (length < 0 || length > upload.length - at) {
                throw unreadable();
            }
            if ("fmt ".equals(tag)) {
                format = length >= 16 && in.getShort(at) == 1 && in.getShort(at + 2) == 1 && in.getInt(at + 4) == RATE && in.getShort(at + 14) == 16;
            } else if ("data".equals(tag)) {
                return of(upload, at, length, format, maxSeconds);
            }
            at += length + length % 2;
        }
        throw unreadable();
    }

    private static Wave of(byte[] upload, int at, int length, boolean format, long maxSeconds) {
        if (!format || length % 2 != 0) {
            throw unreadable();
        }
        double seconds = length / 2.0 / RATE;
        if (seconds < 0.05) {
            throw ApiException.badRequest("Der Ton ist zu kurz.");
        }
        if (seconds > maxSeconds + 0.05) {
            throw ApiException.badRequest("Ein Ton darf höchstens " + maxSeconds + " Sekunden lang sein.");
        }
        ByteBuffer out = ByteBuffer.allocate(HEADER + length).order(ByteOrder.LITTLE_ENDIAN);
        out.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(HEADER - 8 + length).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII))
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16)
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(length).put(upload, at, length);
        return new Wave(out.array(), seconds);
    }

    private static String tag(ByteBuffer in, int at) {
        byte[] tag = new byte[4];
        in.get(at, tag);
        return new String(tag, StandardCharsets.US_ASCII);
    }

    private static ApiException unreadable() {
        return ApiException.badRequest("Diese Aufnahme lässt sich nicht lesen.");
    }
}
