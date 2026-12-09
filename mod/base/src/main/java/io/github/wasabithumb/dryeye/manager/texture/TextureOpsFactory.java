package io.github.wasabithumb.dryeye.manager.texture;

import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Unmodifiable;
import org.jspecify.annotations.NullMarked;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.net.URISyntaxException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@NullMarked
@ApiStatus.Internal
final class TextureOpsFactory {

    private static final Pattern IMPL_CLASS_PATTERN = Pattern.compile("^(TextureOps_[\\d_]+)\\.class$");

    //

    public static TextureOps newInstance(Minecraft mc) {
        Set<String> impls = findImplClasses();
        if (impls.isEmpty()) throw new IllegalStateException("No implementations found");

        Throwable error = null;
        for (String className : impls) {
            Class<?> clazz;
            Constructor<?> con;
            try {
                clazz = Class.forName(className, true, TextureOpsFactory.class.getClassLoader());
                if (!TextureOps.class.isAssignableFrom(clazz)) continue;
                con = clazz.getDeclaredConstructor(Minecraft.class);
            } catch (ClassNotFoundException | NoSuchMethodException | LinkageError ex) {
                if (error == null) {
                    error = ex;
                } else {
                    error.addSuppressed(ex);
                }
                continue;
            }
            try {
                return (TextureOps) con.newInstance(mc);
            } catch (InvocationTargetException ex) {
                Throwable cause = ex.getCause();
                if (cause == null) cause = ex;
                if (error == null) {
                    error = cause;
                } else {
                    error.addSuppressed(cause);
                }
            } catch (ReflectiveOperationException ex) {
                if (error == null) {
                    error = ex;
                } else {
                    error.addSuppressed(ex);
                }
            }
        }

        switch (error) {
            case null -> throw new IllegalStateException("No implementations found");
            case RuntimeException re -> throw re;
            case Error re -> throw re;
            default -> throw new IllegalStateException("Failed to construct any implementation", error);
        }
    }

    private static @Unmodifiable Set<String> findImplClasses() {
        Set<String> ret = new TreeSet<>(Comparator.reverseOrder());
        try (FileSystem fs = FileSystems.newFileSystem(resolveCodeSource())) {
            String pkg = TextureOps.class.getPackageName();
            Path root = fs.getPath(pkg.replace('.', '/'));
            try (Stream<Path> stream = Files.list(root)) {
                Iterator<Path> iter = stream.iterator();
                while (iter.hasNext()) {
                    Path next = iter.next();
                    String name = next.getFileName().toString();
                    Matcher matcher = IMPL_CLASS_PATTERN.matcher(name);
                    if (!matcher.matches()) continue;
                    ret.add(pkg + "." + matcher.group(1));
                }
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to enumerate implementation classes", ex);
        }
        return Collections.unmodifiableSet(ret);
    }

    private static Path resolveCodeSource() {
        try {
            return Path.of(TextureOpsFactory.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException ex) {
            throw new IllegalStateException("Code source is not a valid URI", ex);
        }
    }

    //

    private TextureOpsFactory() { }

}
