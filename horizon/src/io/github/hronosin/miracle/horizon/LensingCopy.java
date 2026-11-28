package io.github.hronosin.miracle.horizon;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Lensing's copy of a game object through its own constructor (see {@link LensingGpu}): no game class in sight, so testable. */
final class LensingCopy {

    private LensingCopy() {
    }

    /**
     * The pipeline's own constructor, each parameter taken from the next field that fits it, in
     * declaration order: the same type (with the same type arguments), or a list where an array or
     * a collection of the same elements is asked for.
     */
    static Object construct(Class<?> c, List<Field> fields, Map<String, Object> values) throws ReflectiveOperationException {
        Constructor<?> ctor = Arrays.stream(c.getDeclaredConstructors())
                .max(java.util.Comparator.comparingInt(Constructor::getParameterCount)).orElseThrow();
        ctor.setAccessible(true);
        Class<?>[] types = ctor.getParameterTypes();
        Type[] generics = ctor.getGenericParameterTypes();
        Object[] args = new Object[types.length];
        boolean[] used = new boolean[fields.size()];
        for (int i = 0; i < types.length; i++) {
            int found = -1;
            for (int k = 0; k < fields.size() && found < 0; k++) {
                if (!used[k] && fits(fields.get(k), types[i], generics[i])) {
                    found = k;
                }
            }
            if (found < 0) {
                throw new IllegalStateException(c.getName() + "'s constructor wants a " + generics[i]
                        + " (parameter " + (i + 1) + ") that no field of it holds");
            }
            used[found] = true;
            Object v = values.get(fields.get(found).getName());
            if (types[i].isArray() && v instanceof List<?> list) {
                v = list.toArray((Object[]) Array.newInstance(types[i].getComponentType(), 0));
            }
            args[i] = v;
        }
        return ctor.newInstance(args);
    }

    private static boolean fits(Field f, Class<?> type, Type generic) {
        Class<?> ft = f.getType();
        if (type.isPrimitive() || ft.isPrimitive()) {
            return ft == type;
        }
        if (type.isArray()) {
            return ft == type || List.class.isAssignableFrom(ft) && type.getComponentType().equals(element(f.getGenericType()));
        }
        if (!type.isAssignableFrom(ft)) {
            return false;
        }
        if (generic instanceof ParameterizedType pg && f.getGenericType() instanceof ParameterizedType pf) {
            return Arrays.equals(pg.getActualTypeArguments(), pf.getActualTypeArguments());
        }
        return true;
    }

    private static Type element(Type listType) {
        return listType instanceof ParameterizedType pt ? pt.getActualTypeArguments()[0] : Object.class;
    }

}
