package io.github.wasabithumb.dryeye.manager.texture;

import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Range;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.lang.annotation.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.*;
import java.util.*;

@NullMarked
@ApiStatus.Internal
abstract class InvokeTextureOps<H extends Record> extends TextureOps {

    private static <I extends Member & AnnotatedElement> WrappedLookup<?, ?> findLookup(I member) {
        WrappedLookup<?, ?> ret = null;

        for (Annotation a : member.getDeclaredAnnotations()) {
            WrappedLookup<?, ?> next = WrappedLookup.receive(a);
            if (next == null) continue;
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

        Map<WrappedLookup<?, ?>, Object> valueCache = HashMap.newHashMap(rc.length);
        Class<?>[] ctorTypes = new Class<?>[rc.length];
        Object[] ctorParams = new Object[rc.length];
        for (int i = 0; i < rc.length; i++) {
            RecordComponent component = rc[i];
            Class<?> type = component.getType();
            WrappedLookup<?, ?> wrapper = findLookup(component.getAccessor());
            Class<?> wrapperType = wrapper.resolvedType();
            if (!type.isAssignableFrom(wrapperType)) {
                throw new IllegalStateException("Component \"" + component.getName() + "\" when annotated with " +
                        wrapper.value.annotationType().getName() + " must be of type " + wrapperType.getName() +
                        " (is " + type.getName() + ")");
            }
            ctorTypes[i] = type;
            ctorParams[i] = valueCache.computeIfAbsent(wrapper, (w) -> w.resolve(lookup));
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

    @Contract("_ -> fail")
    protected static void handleInvokeError(Throwable t) {
        if (t instanceof RuntimeException re) throw re;
        if (t instanceof Error re) throw re;
        throw new IllegalStateException("Invocation raised a checked exception", t);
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

    private static sealed abstract class WrappedLookup<T extends Annotation, O> {

        @SuppressWarnings("unchecked")
        public static <T extends Annotation> @Nullable WrappedLookup<T, ?> receive(T annotation) {
            if (!Lookup.class.equals(annotation.annotationType().getDeclaringClass())) return null;
            return (WrappedLookup<T, ?>) switch (annotation) {
                case Lookup.Type qual -> new Type(qual);
                case Lookup.Method qual -> new Method(qual);
                case Lookup.Constructor qual -> new Constructor(qual);
                default -> throw new IllegalStateException("Unhandled Lookup annotation: " +
                        annotation.annotationType().getName());
            };
        }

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

        private static MethodType composeSignature(Class<?> rType, Lookup.Type[] params, MethodHandles.Lookup lookup) {
            int paramCount = params.length;
            if (paramCount == 0) return MethodType.methodType(rType);
            Class<?>[] paramTypes = new Class<?>[paramCount];
            for (int i = 0; i < paramCount; i++) paramTypes[i] = resolveType(params[i], lookup);
            return MethodType.methodType(rType, paramTypes);
        }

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

        public abstract Class<? super O> resolvedType();

        public abstract O resolve(MethodHandles.Lookup lookup);

        //

        static final class Type extends WrappedLookup<Lookup.Type, Class<?>> {

            Type(Lookup.Type value) {
                super(value);
            }

            //


            @Override
            public Class<? super Class<?>> resolvedType() {
                return Class.class;
            }

            @Override
            public Class<?> resolve(MethodHandles.Lookup lookup) {
                return resolveType(this.value, lookup);
            }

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

        static final class Method extends WrappedLookup<Lookup.Method, MethodHandle> {

            Method(Lookup.Method value) {
                super(value);
            }

            //


            @Override
            public Class<MethodHandle> resolvedType() {
                return MethodHandle.class;
            }

            @Override
            public MethodHandle resolve(MethodHandles.Lookup lookup) {
                Class<?> in = resolveType(this.value.in(), lookup);
                String name = this.value.name();
                MethodType type = composeSignature(
                        resolveType(this.value.returnType(), lookup),
                        this.value.parameterTypes(),
                        lookup
                );
                try {
                    return this.value.isStatic() ?
                            lookup.findStatic(in, name, type) :
                            lookup.findVirtual(in, name, type);
                } catch (NoSuchMethodException ex) {
                    throw new IllegalStateException("Method with name \"" + name + "\" in " +
                            in.getName() + " not found", ex);
                } catch (IllegalAccessException ex) {
                    throw new IllegalStateException("Method with name \"" + name + "\" in " +
                            in.getName() + " is inaccessible to caller", ex);
                }
            }

            @Override
            public int hashCode() {
                int h = 7;
                h = 31 * h + hashType(this.value.in());
                h = 31 * h + this.value.name().hashCode();
                h = 31 * h + Boolean.hashCode(this.value.isStatic());
                h = 31 * h + hashType(this.value.returnType());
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
                if (!this.value.returnType().equals(other.value.returnType())) return false;
                Lookup.Type[] at = this.value.parameterTypes();
                Lookup.Type[] bt = other.value.parameterTypes();
                if (at.length != bt.length) return false;
                for (int i = 0; i < at.length; i++) {
                    if (!eqType(at[i], bt[i])) return false;
                }
                return true;
            }

        }

        static final class Constructor extends WrappedLookup<Lookup.Constructor, MethodHandle> {

            Constructor(Lookup.Constructor value) {
                super(value);
            }

            //

            @Override
            public Class<MethodHandle> resolvedType() {
                return MethodHandle.class;
            }

            @Override
            public MethodHandle resolve(MethodHandles.Lookup lookup) {
                Class<?> in = resolveType(this.value.in(), lookup);
                MethodType type = composeSignature(Void.TYPE, this.value.parameterTypes(), lookup);
                try {
                    return lookup.findConstructor(in, type);
                } catch (NoSuchMethodException ex) {
                    throw new IllegalStateException("Constructor in " + in.getName() + " not found", ex);
                } catch (IllegalAccessException ex) {
                    throw new IllegalStateException("Constructor in " + in.getName() +
                            " is inaccessible to caller", ex);
                }
            }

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
