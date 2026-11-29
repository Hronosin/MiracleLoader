package javax.xml.bind;

import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeFactory;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Base64;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.HexFormat;

/**
 * JAXB's {@code DatatypeConverter}, which Java 11 removed with the whole {@code java.xml.bind}
 * module, written again with what Java has now ({@link Base64}, {@link HexFormat}, and
 * {@code javax.xml.datatype} for dates, which Java kept). Same package, same class, same static
 * methods: code compiled against Java 8 calls it and doesn't know the difference.
 *
 * <p>Old Minecraft mods and the libraries they bundled called it mostly for base64 and hex.
 * Everything here behaves as JAXB's did for valid input; {@code parseQName}, {@code printQName}
 * and {@code setDatatypeConverter} aren't here (nobody called them; adding one is the same work).
 *
 * <p>Why this works: {@code javax.xml.bind} belongs to no module of today's JDK, so a class path
 * may define it again. A package under {@code java.} can't come back this way (the JVM defines
 * those itself only): for those, Machina Temporis' macros redirect the old calls instead.
 */
public final class DatatypeConverter {

    private static final DatatypeFactory DATES;

    static {
        try {
            DATES = DatatypeFactory.newInstance();
        } catch (DatatypeConfigurationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private DatatypeConverter() {
    }

    // --- base64 and hex: what old code called it for ----------------------------------------

    /** Base64 without line breaks. */
    public static String printBase64Binary(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    /** Base64, leniently: whatever isn't of its alphabet (spaces, line breaks) is skipped, as JAXB did. */
    public static byte[] parseBase64Binary(String text) {
        return Base64.getMimeDecoder().decode(text);
    }

    /** Hex, upper case. */
    public static String printHexBinary(byte[] data) {
        return HexFormat.of().withUpperCase().formatHex(data);
    }

    /** Hex, either case; an odd number of digits is an {@link IllegalArgumentException}. */
    public static byte[] parseHexBinary(String text) {
        if (text.length() % 2 != 0) {
            throw new IllegalArgumentException("hexBinary needs to be even-length: " + text);
        }
        return HexFormat.of().parseHex(text);
    }

    // --- strings and numbers, as XML Schema writes them ---------------------------------------

    public static String parseString(String text) {
        return text;
    }

    public static String printString(String value) {
        return value;
    }

    public static BigInteger parseInteger(String text) {
        return new BigInteger(plus(text));
    }

    public static String printInteger(BigInteger value) {
        return value.toString();
    }

    public static int parseInt(String text) {
        return Integer.parseInt(text.trim());
    }

    public static String printInt(int value) {
        return Integer.toString(value);
    }

    public static long parseLong(String text) {
        return Long.parseLong(text.trim());
    }

    public static String printLong(long value) {
        return Long.toString(value);
    }

    public static short parseShort(String text) {
        return Short.parseShort(text.trim());
    }

    public static String printShort(short value) {
        return Short.toString(value);
    }

    public static byte parseByte(String text) {
        return Byte.parseByte(text.trim());
    }

    public static String printByte(byte value) {
        return Byte.toString(value);
    }

    public static long parseUnsignedInt(String text) {
        return Long.parseLong(text.trim());
    }

    public static String printUnsignedInt(long value) {
        return Long.toString(value);
    }

    public static int parseUnsignedShort(String text) {
        return Integer.parseInt(text.trim());
    }

    public static String printUnsignedShort(int value) {
        return Integer.toString(value);
    }

    public static BigDecimal parseDecimal(String text) {
        return new BigDecimal(plus(text));
    }

    public static String printDecimal(BigDecimal value) {
        return value.toPlainString();
    }

    /** {@code INF}, {@code -INF} and {@code NaN} as XML Schema has them. */
    public static float parseFloat(String text) {
        String t = text.trim();
        return switch (t) {
            case "INF" -> Float.POSITIVE_INFINITY;
            case "-INF" -> Float.NEGATIVE_INFINITY;
            case "NaN" -> Float.NaN;
            default -> Float.parseFloat(t);
        };
    }

    public static String printFloat(float value) {
        return Float.isNaN(value) ? "NaN" : value == Float.POSITIVE_INFINITY ? "INF"
                : value == Float.NEGATIVE_INFINITY ? "-INF" : Float.toString(value);
    }

    public static double parseDouble(String text) {
        String t = text.trim();
        return switch (t) {
            case "INF" -> Double.POSITIVE_INFINITY;
            case "-INF" -> Double.NEGATIVE_INFINITY;
            case "NaN" -> Double.NaN;
            default -> Double.parseDouble(t);
        };
    }

    public static String printDouble(double value) {
        return Double.isNaN(value) ? "NaN" : value == Double.POSITIVE_INFINITY ? "INF"
                : value == Double.NEGATIVE_INFINITY ? "-INF" : Double.toString(value);
    }

    /** {@code true} and {@code 1} are true; anything else is false, as JAXB had it. */
    public static boolean parseBoolean(String text) {
        String t = text.trim();
        return t.equals("true") || t.equals("1");
    }

    public static String printBoolean(boolean value) {
        return value ? "true" : "false";
    }

    public static String parseAnySimpleType(String text) {
        return text;
    }

    public static String printAnySimpleType(String value) {
        return value;
    }

    // --- dates: javax.xml.datatype, which Java kept, does the reading and writing -------------

    public static Calendar parseDateTime(String text) {
        return DATES.newXMLGregorianCalendar(text.trim()).toGregorianCalendar();
    }

    public static String printDateTime(Calendar value) {
        return DATES.newXMLGregorianCalendar(gregorian(value)).toXMLFormat();
    }

    public static Calendar parseDate(String text) {
        return parseDateTime(text);
    }

    /** The date part only, as {@code xs:date}. */
    public static String printDate(Calendar value) {
        var c = DATES.newXMLGregorianCalendar(gregorian(value));
        c.setTime(javax.xml.datatype.DatatypeConstants.FIELD_UNDEFINED, javax.xml.datatype.DatatypeConstants.FIELD_UNDEFINED,
                javax.xml.datatype.DatatypeConstants.FIELD_UNDEFINED);
        c.setMillisecond(javax.xml.datatype.DatatypeConstants.FIELD_UNDEFINED);
        return c.toXMLFormat();
    }

    public static Calendar parseTime(String text) {
        return parseDateTime(text);
    }

    /** The time part only, as {@code xs:time}. */
    public static String printTime(Calendar value) {
        var c = DATES.newXMLGregorianCalendar(gregorian(value));
        c.setYear(javax.xml.datatype.DatatypeConstants.FIELD_UNDEFINED);
        c.setMonth(javax.xml.datatype.DatatypeConstants.FIELD_UNDEFINED);
        c.setDay(javax.xml.datatype.DatatypeConstants.FIELD_UNDEFINED);
        return c.toXMLFormat();
    }

    private static GregorianCalendar gregorian(Calendar c) {
        if (c instanceof GregorianCalendar g) {
            return g;
        }
        GregorianCalendar g = new GregorianCalendar(c.getTimeZone());
        g.setTimeInMillis(c.getTimeInMillis());
        return g;
    }

    /** XML Schema allows a leading '+', and spaces around. */
    private static String plus(String text) {
        String t = text.trim();
        return t.startsWith("+") ? t.substring(1) : t;
    }
}
