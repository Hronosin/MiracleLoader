package org.test.oldbind;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Mods;

import javax.xml.bind.DatatypeConverter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.TimeZone;

/** Code as old mods wrote it, calling JAXB's DatatypeConverter as if Java still had it. */
public final class OldBind implements MiracleMod {
    @Override
    public void onLaunch() {
        byte[] psalm = "The Lord is my shepherd".getBytes(StandardCharsets.UTF_8);
        String b64 = DatatypeConverter.printBase64Binary(psalm);
        System.out.println("[old-bind] base64: " + b64);
        System.out.println("[old-bind] back: " + new String(DatatypeConverter.parseBase64Binary(b64.substring(0, 12) + "\n" + b64.substring(12)),
                StandardCharsets.UTF_8));
        String hex = DatatypeConverter.printHexBinary(new byte[]{(byte) 0xCA, (byte) 0xFE, 0x0B, (byte) 0xAB, 0x0E});
        System.out.println("[old-bind] hex: " + hex + ", back: " + DatatypeConverter.parseHexBinary("cafe0bab0e").length + " bytes");
        System.out.println("[old-bind] numbers: " + DatatypeConverter.parseInt(" 42 ") + " " + DatatypeConverter.parseDecimal("+3.50")
                + " " + DatatypeConverter.printDouble(Double.POSITIVE_INFINITY) + " " + DatatypeConverter.parseBoolean("1")
                + " " + DatatypeConverter.printDecimal(new BigDecimal("1E+3")));
        Calendar c = DatatypeConverter.parseDateTime("2018-09-25T12:00:00Z");
        c.setTimeZone(TimeZone.getTimeZone("UTC"));
        System.out.println("[old-bind] Java 11 came out on " + DatatypeConverter.printDate(c) + ", year " + c.get(Calendar.YEAR));
        try {
            DatatypeConverter.parseHexBinary("abc");
            System.out.println("[old-bind] odd hex: parsed?!");
        } catch (IllegalArgumentException e) {
            System.out.println("[old-bind] odd hex: refused");
        }
        System.out.println("[old-bind] DatatypeConverter is from: "
                + Mods.owner(DatatypeConverter.class).map(Mods.Mod::id).orElse("?"));
    }
}
