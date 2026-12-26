package org.spongepowered.asm.util;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * OPWGB's stand-in for Mixin's: reading annotations off ASM's nodes, as Mixin's own does (the
 * reading half: config plugins read their mixins' annotations through it, as conditional-mixin's
 * {@code @Restriction}s from the class {@code MixinService}'s bytecode provider gives).
 */
public final class Annotations {
    private Annotations() {
    }

    public static String getDesc(Class<? extends Annotation> annotationType) {
        return Type.getDescriptor(annotationType);
    }

    public static String getSimpleName(Class<? extends Annotation> annotationType) {
        return annotationType.getSimpleName();
    }

    public static String getSimpleName(AnnotationNode annotation) {
        String d = annotation.desc;
        return d.substring(Math.max(d.lastIndexOf('/'), d.lastIndexOf('$')) + 1, d.length() - 1);
    }

    public static AnnotationNode getVisible(ClassNode node, Class<? extends Annotation> annotationClass) {
        return get(node.visibleAnnotations, Type.getDescriptor(annotationClass));
    }

    public static AnnotationNode getInvisible(ClassNode node, Class<? extends Annotation> annotationClass) {
        return get(node.invisibleAnnotations, Type.getDescriptor(annotationClass));
    }

    public static AnnotationNode getVisible(MethodNode node, Class<? extends Annotation> annotationClass) {
        return get(node.visibleAnnotations, Type.getDescriptor(annotationClass));
    }

    public static AnnotationNode getInvisible(MethodNode node, Class<? extends Annotation> annotationClass) {
        return get(node.invisibleAnnotations, Type.getDescriptor(annotationClass));
    }

    public static AnnotationNode getVisible(FieldNode node, Class<? extends Annotation> annotationClass) {
        return get(node.visibleAnnotations, Type.getDescriptor(annotationClass));
    }

    public static AnnotationNode getInvisible(FieldNode node, Class<? extends Annotation> annotationClass) {
        return get(node.invisibleAnnotations, Type.getDescriptor(annotationClass));
    }

    public static AnnotationNode getVisibleParameter(MethodNode method, Class<? extends Annotation> annotationClass, int paramIndex) {
        return getParameter(method.visibleParameterAnnotations, Type.getDescriptor(annotationClass), paramIndex);
    }

    public static AnnotationNode getInvisibleParameter(MethodNode method, Class<? extends Annotation> annotationClass, int paramIndex) {
        return getParameter(method.invisibleParameterAnnotations, Type.getDescriptor(annotationClass), paramIndex);
    }

    public static AnnotationNode getParameter(List<AnnotationNode>[] parameterAnnotations, String annotationType, int paramIndex) {
        if (parameterAnnotations == null || paramIndex < 0 || paramIndex >= parameterAnnotations.length) {
            return null;
        }
        return get(parameterAnnotations[paramIndex], annotationType);
    }

    /** The first of {@code annotations} of that descriptor, or null. */
    public static AnnotationNode get(List<AnnotationNode> annotations, String annotationType) {
        if (annotations == null) {
            return null;
        }
        for (AnnotationNode a : annotations) {
            if (annotationType.equals(a.desc)) {
                return a;
            }
        }
        return null;
    }

    public static <T> T getValue(AnnotationNode annotation) {
        return getValue(annotation, "value");
    }

    /** The value of {@code key}, as ASM keeps it (an enum's as its descriptor and name), or null if it isn't written. */
    @SuppressWarnings("unchecked")
    public static <T> T getValue(AnnotationNode annotation, String key) {
        if (annotation == null || annotation.values == null) {
            return null;
        }
        for (int i = 0; i < annotation.values.size() - 1; i += 2) {
            if (annotation.values.get(i).equals(key)) {
                return (T) annotation.values.get(i + 1);
            }
        }
        return null;
    }

    public static <T> T getValue(AnnotationNode annotation, String key, T defaultValue) {
        T value = getValue(annotation, key);
        return value != null ? value : defaultValue;
    }

    /** The value of {@code key}, else the annotation type's default for it. */
    @SuppressWarnings("unchecked")
    public static <T> T getValue(AnnotationNode annotation, String key, Class<?> annotationClass) {
        if (annotationClass == null) {
            throw new NullPointerException("annotationClass cannot be null");
        }
        Object value = getValue(annotation, key);
        if (value == null) {
            try {
                value = annotationClass.getDeclaredMethod(key).getDefaultValue();
            } catch (NoSuchMethodException e) {
                // no such element: null
            }
        }
        return (T) value;
    }

    public static <T extends Enum<T>> T getValue(AnnotationNode annotation, String key, Class<T> enumClass, T defaultValue) {
        String[] value = getValue(annotation, key);
        return value == null ? defaultValue : Enum.valueOf(enumClass, value[1]);
    }

    /** The values of {@code key} as a list: one written alone is a list of it; none, an empty list. */
    @SuppressWarnings("unchecked")
    public static <T> List<T> getValue(AnnotationNode annotation, String key, boolean notNull) {
        Object value = getValue(annotation, key);
        if (value instanceof List<?> list) {
            return (List<T>) list;
        }
        if (value != null) {
            List<T> one = new ArrayList<>();
            one.add((T) value);
            return one;
        }
        return Collections.emptyList();
    }

    public static <T extends Enum<T>> List<T> getValue(AnnotationNode annotation, String key, boolean notNull, Class<T> enumClass) {
        Object value = getValue(annotation, key);
        List<T> out = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object o : list) {
                out.add(Enum.valueOf(enumClass, ((String[]) o)[1]));
            }
        } else if (value instanceof String[] one) {
            out.add(Enum.valueOf(enumClass, one[1]));
        }
        return out;
    }
}
