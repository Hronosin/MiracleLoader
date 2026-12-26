package io.github.hronosin.miracle.opwgb.run;

import io.github.hronosin.miracle.opwgb.read.Json;
import net.fabricmc.loader.api.metadata.ContactInformation;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModEnvironment;
import net.fabricmc.loader.api.metadata.Person;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** What a translated mod's {@code fabric.mod.json} says, as Fabric's metadata answers it. */
final class Meta {

    private Meta() {
    }

    static List<Person> people(Object list) {
        List<Person> out = new ArrayList<>();
        for (Object p : Json.arr(list)) {
            if (p instanceof Map<?, ?> m) {
                if (m.get("name") != null) {                // a person without a name (Fabric refuses one): left out
                    out.add(person(String.valueOf(m.get("name")), contact(m.get("contact"))));
                }
            } else if (p != null) {
                out.add(person(String.valueOf(p), ContactInformation.EMPTY));
            }
        }
        return out;
    }

    private static Person person(String name, ContactInformation contact) {
        return new Person() {
            @Override
            public String getName() {
                return name;
            }

            @Override
            public ContactInformation getContact() {
                return contact;
            }

            @Override
            public String toString() {
                return name;
            }
        };
    }

    static ContactInformation contact(Object o) {
        if (!(o instanceof Map<?, ?> m) || m.isEmpty()) {
            return ContactInformation.EMPTY;
        }
        Map<String, String> map = new LinkedHashMap<>();
        m.forEach((k, v) -> map.put(String.valueOf(k), String.valueOf(v)));
        return new ContactInformation() {
            @Override
            public Optional<String> get(String key) {
                return Optional.ofNullable(map.get(key));
            }

            @Override
            public Map<String, String> asMap() {
                return Map.copyOf(map);
            }
        };
    }

    static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof String s) {
            out.add(s);
        } else {
            Json.arr(o).forEach(x -> out.add(String.valueOf(x)));
        }
        return out;
    }

    static ModEnvironment environment(Object o) {
        return switch (o instanceof String s ? s : "*") {
            case "client" -> ModEnvironment.CLIENT;
            case "server" -> ModEnvironment.SERVER;
            default -> ModEnvironment.UNIVERSAL;
        };
    }

    /** The icon for {@code size}: the one given, or of a map of sizes, the smallest at least as big (else the biggest). */
    static Optional<String> icon(Object o, int size) {
        if (o instanceof String s) {
            return Optional.of(s);
        }
        if (!(o instanceof Map<?, ?> m) || m.isEmpty()) {
            return Optional.empty();
        }
        String best = null;
        int bestSize = -1;
        for (var e : m.entrySet()) {
            int s;
            try {
                s = Integer.parseInt(String.valueOf(e.getKey()));
            } catch (NumberFormatException ex) {
                continue;
            }
            boolean better = best == null || s >= size && (bestSize < size || s < bestSize) || bestSize < size && s > bestSize;
            if (better) {
                best = String.valueOf(e.getValue());
                bestSize = s;
            }
        }
        return Optional.ofNullable(best);
    }

    static Map<String, CustomValue> custom(Object o) {
        Map<String, CustomValue> out = new LinkedHashMap<>();
        if (o instanceof Map<?, ?> m) {
            m.forEach((k, v) -> out.put(String.valueOf(k), value(v)));
        }
        return out;
    }

    static CustomValue value(Object v) {
        if (v instanceof Map<?, ?> m) {
            return new Obj(custom(m));
        }
        if (v instanceof List<?> l) {
            List<CustomValue> items = new ArrayList<>();
            l.forEach(x -> items.add(value(x)));
            return new Arr(items);
        }
        return new Val(v);
    }

    private abstract static class Base implements CustomValue {
        @Override
        public CvObject getAsObject() {
            throw new ClassCastException("not an object: " + getType());
        }

        @Override
        public CvArray getAsArray() {
            throw new ClassCastException("not an array: " + getType());
        }

        @Override
        public String getAsString() {
            throw new ClassCastException("not a string: " + getType());
        }

        @Override
        public Number getAsNumber() {
            throw new ClassCastException("not a number: " + getType());
        }

        @Override
        public boolean getAsBoolean() {
            throw new ClassCastException("not a boolean: " + getType());
        }
    }

    private static final class Val extends Base {
        private final Object v;

        Val(Object v) {
            this.v = v;
        }

        @Override
        public CvType getType() {
            return v == null ? CvType.NULL : v instanceof String ? CvType.STRING : v instanceof Number ? CvType.NUMBER : CvType.BOOLEAN;
        }

        @Override
        public String getAsString() {
            return v instanceof String s ? s : super.getAsString();
        }

        @Override
        public Number getAsNumber() {
            return v instanceof Number n ? n : super.getAsNumber();
        }

        @Override
        public boolean getAsBoolean() {
            return v instanceof Boolean b ? b : super.getAsBoolean();
        }
    }

    private static final class Obj extends Base implements CustomValue.CvObject {
        private final Map<String, CustomValue> map;

        Obj(Map<String, CustomValue> map) {
            this.map = map;
        }

        @Override
        public CvType getType() {
            return CvType.OBJECT;
        }

        @Override
        public CvObject getAsObject() {
            return this;
        }

        @Override
        public int size() {
            return map.size();
        }

        @Override
        public boolean containsKey(String key) {
            return map.containsKey(key);
        }

        @Override
        public CustomValue get(String key) {
            return map.get(key);
        }

        @Override
        public Iterator<Map.Entry<String, CustomValue>> iterator() {
            return map.entrySet().iterator();
        }
    }

    private static final class Arr extends Base implements CustomValue.CvArray {
        private final List<CustomValue> items;

        Arr(List<CustomValue> items) {
            this.items = items;
        }

        @Override
        public CvType getType() {
            return CvType.ARRAY;
        }

        @Override
        public CvArray getAsArray() {
            return this;
        }

        @Override
        public int size() {
            return items.size();
        }

        @Override
        public CustomValue get(int index) {
            return items.get(index);
        }

        @Override
        public Iterator<CustomValue> iterator() {
            return items.iterator();
        }
    }
}
