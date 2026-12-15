package com.goo.goo_lib.common.physics.native_;

import com.github.stephengold.joltjni.Jolt;
import com.github.stephengold.joltjni.NativeLibraryLoader;
import com.goo.goo_lib.common.GooLib;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * Thread-safe, idempotent bootstrap for loading the JoltJNI ReleaseDp native library
 * (Windows x64 and Linux x64) and registering Jolt's allocator, factory, and types.
 */
public final class JoltNativeLoader {
    private static final String JOLT_VERSION_TAG = "8.0.0-ReleaseDp";
    private static final String WIN64_RESOURCE = "/windows/x86-64/com/github/stephengold/joltjni.dll";
    private static final String LINUX64_RESOURCE = "/linux/x86-64/com/github/stephengold/libjoltjni.so";

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private JoltNativeLoader() {
    }

    /**
     * Ensures the JoltJNI native library is loaded and initialized.
     *
     * @return {@code true} if JoltJNI is ready for use on this platform, {@code false} otherwise.
     */
    public static boolean ensureLoaded() {
        if (initialized) {
            return available;
        }
        synchronized (JoltNativeLoader.class) {
            if (initialized) {
                return available;
            }
            try {
                NativeTarget target = detectTarget();
                if (target == null) {
                    GooLib.LOGGER.error(
                            "JoltJNI physics disabled: unsupported OS/arch ({} / {}). Supported: Windows x64, Linux x64.",
                            System.getProperty("os.name"), System.getProperty("os.arch")
                    );
                    available = false;
                    initialized = true;
                    return false;
                }

                Path extracted = extractNative(target);
                if (!NativeLibraryLoader.loadLibrary(extracted.toAbsolutePath().toString())) {
                    throw new UnsatisfiedLinkError("NativeLibraryLoader.loadLibrary failed for " + extracted);
                }

                Jolt.registerDefaultAllocator();
                if (!Jolt.newFactory()) {
                    throw new IllegalStateException("Jolt.newFactory() returned false");
                }
                Jolt.registerTypes();

                GooLib.LOGGER.info("Loaded JoltJNI {} ({}) from {}", Jolt.versionString(), Jolt.buildType(), extracted);
                available = true;
            } catch (Throwable t) {
                GooLib.LOGGER.error("Failed to load JoltJNI native library; physics system disabled", t);
                available = false;
            } finally {
                initialized = true;
            }
            return available;
        }
    }

    public static boolean isAvailable() {
        return initialized && available;
    }

    private static NativeTarget detectTarget() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        boolean is64BitX86 = arch.contains("amd64") || arch.contains("x86_64");
        if (!is64BitX86) {
            return null;
        }
        if (os.contains("win")) {
            return new NativeTarget(WIN64_RESOURCE, "joltjni.dll");
        }
        if (os.contains("linux")) {
            return new NativeTarget(LINUX64_RESOURCE, "libjoltjni.so");
        }
        return null;
    }

    private static Path extractNative(NativeTarget target) throws IOException {
        Path cacheDir = resolveCacheDir();
        Files.createDirectories(cacheDir);
        Path dest = cacheDir.resolve(target.fileName());

        try (InputStream in = openNativeResource(target.resourcePath())) {
            if (in == null) {
                throw new IOException("Missing JoltJNI native resource on classpath: " + target.resourcePath());
            }
            byte[] bytes = in.readAllBytes();
            if (!Files.exists(dest) || Files.size(dest) != bytes.length) {
                Path tmp = cacheDir.resolve(target.fileName() + ".tmp");
                Files.write(tmp, bytes);
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        return dest;
    }

    private static InputStream openNativeResource(String resourcePath) {
        InputStream in = JoltNativeLoader.class.getResourceAsStream(resourcePath);
        if (in != null) return in;

        in = Jolt.class.getResourceAsStream(resourcePath);
        if (in != null) return in;

        String relative = resourcePath.startsWith("/") ? resourcePath.substring(1) : resourcePath;
        ClassLoader ctxLoader = Thread.currentThread().getContextClassLoader();
        if (ctxLoader != null) {
            in = ctxLoader.getResourceAsStream(relative);
            if (in != null) return in;
        }
        return ClassLoader.getSystemResourceAsStream(relative);
    }

    private static Path resolveCacheDir() {
        try {
            Path gameDir = FMLPaths.GAMEDIR.get();
            if (gameDir != null) {
                return gameDir.resolve(".goo_lib").resolve("natives").resolve(JOLT_VERSION_TAG);
            }
        } catch (Throwable ignored) {
            // Outside FML (e.g., standalone unit tests)
        }
        return Path.of(System.getProperty("java.io.tmpdir"), "goo_lib-natives", JOLT_VERSION_TAG);
    }

    private record NativeTarget(String resourcePath, String fileName) {
    }
}
