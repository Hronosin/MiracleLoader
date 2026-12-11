package net.fabricmc.loader.api.metadata;

import java.util.Map;

/** OPWGB's stand-in for Fabric's: one value of a mod's "custom" section in fabric.mod.json. */
public interface CustomValue {
    enum CvType {
        OBJECT, ARRAY, STRING, NUMBER, BOOLEAN, NULL
    }

    CvType getType();

    CvObject getAsObject();

    CvArray getAsArray();

    String getAsString();

    Number getAsNumber();

    boolean getAsBoolean();

    interface CvObject extends CustomValue, Iterable<Map.Entry<String, CustomValue>> {
        int size();

        boolean containsKey(String key);

        CustomValue get(String key);
    }

    interface CvArray extends CustomValue, Iterable<CustomValue> {
        int size();

        CustomValue get(int index);
    }
}
