package com.muse.fridgehub;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

/**
 * QR decode for the family setup code (v2.8.2), via the bundled
 * ZXing core jar (libs/zxing-core-3.5.3.jar, Apache-2.0 — see
 * THIRD_PARTY_NOTICES.md). Pure Java, no Android types, so the
 * encode -> luminance -> decode round-trip runs in desktop tests;
 * the camera feeds Y-plane bytes to decodeYuv. Ported from Recipe
 * Box's QrCodes (its scanner works on Matthew's Pixel; Fridge Hub's
 * old dialog scanner did not).
 *
 * Nothing here logs: the QR contents are the password-equivalent
 * setup code.
 */
public final class QrCodes {
    private QrCodes() {}

    /**
     * Decode a QR from a camera Y plane (luminance only, one byte per
     * pixel, tightly packed rows — the caller strips row padding).
     * Returns the decoded text, or null when no QR is in frame yet.
     * QR is rotation-invariant in ZXing, so sensor orientation does
     * not matter here.
     */
    public static String decodeYuv(byte[] y, int width, int height) {
        if (y == null || width <= 0 || height <= 0
                || y.length < width * height)
            return null;
        return decode(new PlanarYUVLuminanceSource(
                y, width, height, 0, 0, width, height, false));
    }

    private static String decode(LuminanceSource source) {
        // Fast pass first (most frames), TRY_HARDER second (glare,
        // angle, small in frame) — camera frames stay cheap.
        String fast = decodeOnce(source, false);
        return fast != null ? fast : decodeOnce(source, true);
    }

    private static String decodeOnce(LuminanceSource source,
                                     boolean tryHarder) {
        Map<DecodeHintType, Object> hints =
                new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS,
                EnumSet.of(BarcodeFormat.QR_CODE));
        if (tryHarder) hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        MultiFormatReader reader = new MultiFormatReader();
        try {
            Result r = reader.decode(
                    new BinaryBitmap(new HybridBinarizer(source)), hints);
            return r == null ? null : r.getText();
        } catch (Exception e) {
            // NotFound / Checksum / Format: no readable QR in this
            // frame. The scanner just keeps looking.
            return null;
        } finally {
            reader.reset();
        }
    }
}
