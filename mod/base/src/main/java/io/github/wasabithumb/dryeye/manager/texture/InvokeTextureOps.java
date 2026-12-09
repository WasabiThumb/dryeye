package io.github.wasabithumb.dryeye.manager.texture;

import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.UnknownNullability;
import org.jspecify.annotations.NullMarked;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.annotation.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.*;
import java.util.*;

@NullMarked
@ApiStatus.Internal
abstract class InvokeTextureOps<H extends Record> extends TextureOps {

    private static final Map<Class<?>, Class<?>> UNBOX_LUT;
    static {
        Map<Class<?>, Class<?>> lut = new IdentityHashMap<>(9);
        lut.put(Boolean.class, Boolean.TYPE);
        lut.put(Byte.class, Byte.TYPE);
        lut.put(Short.class, Short.TYPE);
        lut.put(Character.class, Character.TYPE);
        lut.put(Integer.class, Integer.TYPE);
        lut.put(Long.class, Long.TYPE);
        lut.put(Float.class, Float.TYPE);
        lut.put(Double.class, Double.TYPE);
        lut.put(Void.class, Void.TYPE);
        UNBOX_LUT = Collections.unmodifiableMap(lut);
    }

    private static Class<?> boxType(Class<?> c) {
        if (c.isArray()) return boxType(c.componentType()).arrayType();
        if (!c.isPrimitive()) return c;
        return switch (c.getName().charAt(0)) {
            case 'b' -> Boolean.TYPE.equals(c) ? Boolean.class : Byte.class;
            case 'c' -> Character.class;
            case 's' -> Short.class;
            case 'i' -> Integer.class;
            case 'l' -> Long.class;
            case 'f' -> Float.class;
            case 'd' -> Double.class;
            case 'v' -> Void.class;
            default -> throw new IllegalStateException("Unreachable code");
        };
    }

    private static Class<?> unboxType(Class<?> c) {
        if (c.isArray()) return unboxType(c.componentType()).arrayType();
        if (c.isPrimitive()) return c;
        Class<?> unboxed = UNBOX_LUT.get(c);
        return unboxed == null ? c : unboxed;
    }

    private static Class<?> resolveType(Lookup.Type src, MethodHandles.Lookup lookup) {
        Class<?> c;
        if (src.name().isEmpty()) {
            c = src.value();
        } else {
            ClassLoader cl = Thread.currentThread().getContextClassLoader();
            if (cl == null) cl = ClassLoader.getSystemClassLoader();
            try {
                c = lookup.findClass(src.name());
            } catch (ClassNotFoundException ex) {
                throw new IllegalStateException("Unresolvable type", ex);
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException("Class is not accessible to caller", ex);
            } catch (LinkageError ex) {
                throw new IllegalStateException("Class failed to link", ex);
            }
            if (!Object.class.equals(src.value()) && !src.value().isAssignableFrom(c)) {
                throw new IllegalStateException("Constraint " + src.value().getName() +
                        " does not match named type " + c.getName());
            }
        }
        boolean primitive = src.isPrimitive();
        if (primitive != c.isPrimitive()) {
            c = primitive ? unboxType(c) : boxType(c);
        }
        for (int i = 0; i < src.array(); i++) {
            c = c.arrayType();
        }
        return c;
    }

    private static MethodHandle resolveMethod(Lookup.Method src, MethodHandles.Lookup lookup) {
        Class<?> in = resolveType(src.in(), lookup);
        Class<?> rType = resolveType(src.returnType(), lookup);
        int paramCount = src.parameterTypes().length;

        MethodType type;
        if (paramCount == 0) {
            type = MethodType.methodType(rType);
        } else {
            Class<?>[] pTypes = new Class<?>[paramCount];
            for (int i = 0; i < paramCount; i++) pTypes[i] = resolveType(src.parameterTypes()[i], lookup);
            type = MethodType.methodType(rType, pTypes);
        }

        try {
            return src.isStatic() ?
                    lookup.findStatic(in, src.name(), type) :
                    lookup.findVirtual(in, src.name(), type);
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException("Unresolvable method", ex);
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException("Method is not accessible to caller", ex);
        }
    }

    private static MethodHandle resolveConstructor(Lookup.Constructor src, MethodHandles.Lookup lookup) {
        Class<?> in = resolveType(src.in(), lookup);
        MethodType type;
        int paramCount = src.parameterTypes().length;

        if (paramCount == 0) {
            type = MethodType.methodType(Void.TYPE);
        } else {
            Class<?>[] pTypes = new Class<?>[paramCount];
            for (int i = 0; i < paramCount; i++) pTypes[i] = resolveType(src.parameterTypes()[i], lookup);
            type = MethodType.methodType(Void.TYPE, pTypes);
        }

        try {
            return lookup.findConstructor(in, type);
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException("Unresolvable constructor", ex);
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException("Constructor is not accessible to caller", ex);
        }
    }

    private static <I extends Member & AnnotatedElement> WrappedLookup<?> findLookup(I member) {
        WrappedLookup<?> ret = null;

        for (Annotation a : member.getDeclaredAnnotations()) {
            Class<? extends Annotation> ac = a.annotationType();
            if (!Lookup.class.equals(ac.getDeclaringClass())) continue;

            WrappedLookup<?> next;
            if (Lookup.Type.class.isAssignableFrom(ac)) {
                next = new WrappedLookup.Type((Lookup.Type) a);
            } else if (Lookup.Method.class.isAssignableFrom(ac)) {
                next = new WrappedLookup.Method((Lookup.Method) a);
            } else if (Lookup.Constructor.class.isAssignableFrom(ac)) {
                next = new WrappedLookup.Constructor((Lookup.Constructor) a);
            } else {
                throw new IllegalStateException("Unhandled lookup annotation: " + ac.getName());
            }

            if (ret == null) {
                ret = next;
                continue;
            }
            throw new IllegalStateException("Multiple lookup annotations present on member \"" +
                    member.getName() + "\"");
        }

        if (ret == null) {
            throw new IllegalStateException("No lookup annotations present on member \"" +
                    member.getName() + "\"");
        }

        return ret;
    }

    private static <R extends Record> R initHandles(Class<R> clazz, MethodHandles.Lookup lookup) {
        RecordComponent[] rc = clazz.getRecordComponents();
        if (rc == null) throw new IllegalStateException("Class " + clazz.getName() + " is not a record");

        Map<WrappedLookup<?>, Object> valueCache = HashMap.newHashMap(rc.length);
        Class<?>[] ctorTypes = new Class<?>[rc.length];
        Object[] ctorParams = new Object[rc.length];
        for (int i = 0; i < rc.length; i++) {
            RecordComponent component = rc[i];
            Class<?> type = component.getType();
            WrappedLookup<?> a = findLookup(component.getAccessor());
            Object value = valueCache.get(a);
            if (value == null) {
                value = switch (a) {
                    case WrappedLookup.Type t -> {
                        if (!Class.class.isAssignableFrom(type)) {
                            throw new IllegalStateException("Component " + component.getName() +
                                    " @Lookup.Type annotation is of type " + type.getName() +
                                    " (expected Class)");
                        }
                        yield resolveType(t.value, lookup);
                    }
                    case WrappedLookup.Method m -> {
                        if (!MethodHandle.class.isAssignableFrom(type)) {
                            throw new IllegalStateException("Component " + component.getName() +
                                    " @Lookup.Method annotation is of type " + type.getName() +
                                    " (expected MethodHandle)");
                        }
                        yield resolveMethod(m.value, lookup);
                    }
                    case WrappedLookup.Constructor c -> {
                        if (!MethodHandle.class.isAssignableFrom(type)) {
                            throw new IllegalStateException("Component " + component.getName() +
                                    " @Lookup.Method annotation is of type " + type.getName() +
                                    " (expected MethodHandle)");
                        }
                        yield resolveConstructor(c.value, lookup);
                    }
                };
                valueCache.put(a, value);
            }
            ctorTypes[i] = type;
            ctorParams[i] = value;
        }

        Constructor<? extends R> ctor;
        try {
            ctor = clazz.getDeclaredConstructor(ctorTypes);
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException("Primary constructor for record class " +
                    clazz.getName() + " does not exist", ex);
        }

        try {
            ctor.setAccessible(true);
        } catch (InaccessibleObjectException ex) {
            throw new IllegalStateException("Primary constructor for record class " +
                    clazz.getName() + " could not be made accessible", ex);
        }

        try {
            return ctor.newInstance(ctorParams);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause();
            if (cause == null) cause = ex;
            if (cause instanceof RuntimeException re) throw re;
            if (cause instanceof Error re) throw re;
            throw new IllegalStateException("Primary constructor for record class " +
                    clazz.getName() + " raised a checked exception", cause);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Unexpected reflection error", ex);
        }
    }

    protected static @UnknownNullability Object call(MethodHandle handle, Object... args) {
        try {
            return handle.invoke(args);
        } catch (Throwable t) {
            switch (t) {
                case RuntimeException re -> throw re;
                case Error re -> throw re;
                case IOException e -> throw new UncheckedIOException(e);
                default -> throw new IllegalStateException("Invocation raised a checked exception", t);
            }
        }
    }

    //

    protected final H handles;

    protected InvokeTextureOps(Minecraft mc) {
        super(mc);
        this.handles = initHandles(this.handlesClass(), MethodHandles.lookup());
    }

    protected abstract Class<H> handlesClass();

    //

    protected static final class Lookup {

        @Documented
        @Retention(RetentionPolicy.RUNTIME)
        @Target(ElementType.METHOD)
        public @interface Type {
            Class<?> value() default Object.class;
            String name() default "";
            boolean isPrimitive() default false;
            @Range(from = 0, to = 255) int array() default 0;
        }

        @Documented
        @Retention(RetentionPolicy.RUNTIME)
        @Target(ElementType.METHOD)
        public @interface Method {
            Type in();
            String name();
            Type returnType();
            Type[] parameterTypes() default { };
            boolean isStatic() default false;
        }

        @Documented
        @Retention(RetentionPolicy.RUNTIME)
        @Target(ElementType.METHOD)
        public @interface Constructor {
            Type in();
            Type[] parameterTypes() default { };
        }

        //

        private Lookup() { }

    }

    private static sealed abstract class WrappedLookup<T extends Annotation> {

        protected static int hashType(Lookup.Type t) {
            int h = 7;
            h = 31 * h + (t.name().isEmpty() ? t.value() : t.name()).hashCode();
            h = 31 * h + Boolean.hashCode(t.isPrimitive());
            h = 31 * h + Integer.hashCode(t.array());
            return h;
        }

        protected static boolean eqType(Lookup.Type a, Lookup.Type b) {
            String an = a.name();
            String bn = b.name();
            if (an.isEmpty()) {
                if (!bn.isEmpty()) return false;
                if (!a.value().equals(b.value())) return false;
            } else if (bn.isEmpty()) {
                return false;
            } else if (!an.equals(bn)) {
                return false;
            }
            return a.isPrimitive() == b.isPrimitive() &&
                    a.array() == b.array();
        }

        //

        protected final T value;

        protected WrappedLookup(T value) {
            this.value = value;
        }

        //

        static final class Type extends WrappedLookup<Lookup.Type> {

            Type(Lookup.Type value) {
                super(value);
            }

            //

            @Override
            public int hashCode() {
                return hashType(this.value);
            }

            @Override
            public boolean equals(Object obj) {
                if (this == obj) return true;
                if (!(obj instanceof Type other)) return false;
                return eqType(this.value, other.value);
            }

        }

        static final class Method extends WrappedLookup<Lookup.Method> {

            Method(Lookup.Method value) {
                super(value);
            }

            //

            @Override
            public int hashCode() {
                int h = 7;
                h = 31 * h + hashType(this.value.in());
                h = 31 * h + this.value.name().hashCode();
                h = 31 * h + Boolean.hashCode(this.value.isStatic());
                for (Lookup.Type t : this.value.parameterTypes()) {
                    h = 31 * h + hashType(t);
                }
                return h;
            }

            @Override
            public boolean equals(Object obj) {
                if (this == obj) return true;
                if (!(obj instanceof Method other)) return false;
                if (!eqType(this.value.in(), other.value.in())) return false;
                if (!this.value.name().equals(other.value.name())) return false;
                if (this.value.isStatic() != other.value.isStatic()) return false;
                Lookup.Type[] at = this.value.parameterTypes();
                Lookup.Type[] bt = other.value.parameterTypes();
                if (at.length != bt.length) return false;
                for (int i = 0; i < at.length; i++) {
                    if (!eqType(at[i], bt[i])) return false;
                }
                return true;
            }

        }

        static final class Constructor extends WrappedLookup<Lookup.Constructor> {

            Constructor(Lookup.Constructor value) {
                super(value);
            }

            //

            @Override
            public int hashCode() {
               int h = 7;
               h = 31 * h + hashType(this.value.in());
               for (Lookup.Type t : this.value.parameterTypes()) {
                   h = 31 * h + hashType(t);
               }
               return h;
            }

            @Override
            public boolean equals(Object obj) {
                if (this == obj) return true;
                if (!(obj instanceof Constructor other)) return false;
                if (!eqType(this.value.in(), other.value.in())) return false;
                Lookup.Type[] at = this.value.parameterTypes();
                Lookup.Type[] bt = other.value.parameterTypes();
                if (at.length != bt.length) return false;
                for (int i = 0; i < at.length; i++) {
                    if (!eqType(at[i], bt[i])) return false;
                }
                return true;
            }

        }

    }

}
