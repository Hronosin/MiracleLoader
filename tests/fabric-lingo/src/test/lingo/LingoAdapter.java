package test.lingo;

import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.LanguageAdapterException;
import net.fabricmc.loader.api.ModContainer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * What Fabric Language Kotlin's KotlinAdapter does (javap of 1.14.4), without kotlin-reflect: a
 * class that is a Kotlin {@code object} (its {@code public static final INSTANCE}) is that
 * instance, another a new one; {@code Object::member} the object's property (its getter) or its
 * method as the type asked for; {@code Class::member} of a class that isn't an object goes to
 * Fabric's default adapter ({@link LanguageAdapter#getDefault()}), as KotlinAdapter's does.
 */
public class LingoAdapter implements LanguageAdapter {

    public LingoAdapter() {
        System.out.println("[lingo] adapter made");
    }

    private static Object object(Class<?> c) {
        try {
            Field f = c.getDeclaredField("INSTANCE");
            return Modifier.isStatic(f.getModifiers()) && f.getType() == c ? f.get(null) : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    @Override
    public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
        String[] parts = value.split("::");
        if (parts.length > 2) {
            throw new LanguageAdapterException("Invalid handle format: " + value);
        }
        Class<?> c;
        try {
            c = Class.forName(parts[0]);        // as KotlinAdapter: its own loader's (the game's, under Fabric)
        } catch (ClassNotFoundException e) {
            throw new LanguageAdapterException(e);
        }
        Object o = object(c);
        System.out.println("[lingo] " + mod.getMetadata().getId() + ": " + value + " as " + type.getSimpleName()
                + (o != null ? ", an object" : ""));
        try {
            if (parts.length == 1) {
                if (!type.isAssignableFrom(c)) {
                    throw new LanguageAdapterException("Class " + c.getName() + " cannot be cast to " + type.getName() + "!");
                }
                return type.cast(o != null ? o : c.getDeclaredConstructor().newInstance());
            }
            if (o == null) {
                return LanguageAdapter.getDefault().create(mod, value, type);
            }
            String getter = "get" + Character.toUpperCase(parts[1].charAt(0)) + parts[1].substring(1);
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(getter) && m.getParameterCount() == 0) {
                    return type.cast(m.invoke(o));
                }
            }
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(parts[1])) {
                    var h = java.lang.invoke.MethodHandles.lookup().unreflect(m).bindTo(o);
                    return java.lang.invoke.MethodHandleProxies.asInterfaceInstance(type, h);
                }
            }
            throw new LanguageAdapterException("Could not find " + value + "!");
        } catch (ReflectiveOperationException e) {
            throw new LanguageAdapterException(e);
        }
    }
}
