import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;
import javax.tools.ToolProvider;

/** Invoked by Maven with JDK 17. APK assembly is intentionally limited to this project's AARs. */
public final class BuildApk {
    private static final Path WORK = Path.of("target/apk");
    private static final String OUT = "target/ushutrace-debug.apk";
    private static final String MIN_API = "24";
    private static final String EXE = File.separatorChar == '\\' ? ".exe" : "";
    private static final Path JDK = Path.of(System.getProperty("java.home"), "bin");
    private static Path tools;

    public static void main(String[] args) throws Exception {
        String home = System.getenv("ANDROID_HOME");
        if (home == null) home = System.getenv("ANDROID_SDK_ROOT");
        if (home == null) throw new IllegalStateException("Set ANDROID_HOME to an Android SDK");
        tools = Path.of(home, "build-tools", args[1]);
        String api = Path.of(home, "platforms", "android-" + args[0], "android.jar").toString();
        if (!Files.exists(Path.of(api)) || !Files.isDirectory(tools))
            throw new IllegalStateException("Install platforms;android-" + args[0] + " and build-tools;" + args[1]);

        if (Files.isDirectory(WORK)) {
            try (var old = Files.walk(WORK)) {
                for (var file : old.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
        Files.createDirectories(WORK.resolve("classes"));
        Files.createDirectories(WORK.resolve("src"));
        Files.createDirectories(WORK.resolve("dex"));
        List<String> jars = new ArrayList<>();
        List<String> resources = new ArrayList<>();
        Map<String, Path> natives = new TreeMap<>();
        try (var deps = Files.list(Path.of("target/deps"))) {
            for (Path dep : deps.sorted().toList()) {
                String name = dep.getFileName().toString();
                if (name.endsWith(".aar")) {
                    Path dir = WORK.resolve(name);
                    unpack(dep, dir);
                    jars.add(dir.resolve("classes.jar").toString());
                    if (Files.isDirectory(dir.resolve("res"))) resources.add(compileRes(dir.resolve("res"), name));
                } else if (name.startsWith("gdx-platform-natives-")) {
                    String abi = name.substring("gdx-platform-natives-".length(), name.length()-4);
                    natives.put("lib/" + abi + "/libgdx.so", dep);
                } else if (name.endsWith(".jar")) jars.add(dep.toString());
            }
        }
        if (natives.size() != 4) throw new IOException("Expected the four libGDX native ABI archives");
        resources.add(compileRes(Path.of("src/main/res"), "app"));
        var link = new ArrayList<>(List.of(exe("aapt2"), "link", "-o", "target/apk/base.apk",
                "--manifest", "src/main/AndroidManifest.xml", "--java", "target/apk/src",
                "--extra-packages", "com.badlogic.gdx.backends.android:androidx.core",
                "-I", api, "-A", "../core/src/main/resources", "--min-sdk-version", MIN_API,
                "--target-sdk-version", args[0], "--auto-add-overlay"));
        for (String res : resources) { link.add("-R"); link.add(res); }
        run(link);

        var options = new ArrayList<>(List.of("-encoding", "UTF-8", "-source", "8", "-target", "8",
                "-bootclasspath", tools.resolve("core-lambda-stubs.jar") + File.pathSeparator + api, "-classpath", String.join(File.pathSeparator, jars),
                "-d", "target/apk/classes"));
        for (String folder : List.of("src/main/java", "target/apk/src")) {
            try (var tree = Files.walk(Path.of(folder))) {
                tree.map(Path::toString).filter(f -> f.endsWith(".java")).sorted().forEach(options::add);
            }
        }
        if (ToolProvider.getSystemJavaCompiler().run(null, null, null, options.toArray(String[]::new)) != 0)
            throw new IOException("Android Java compilation failed");
        Path classes = WORK.resolve("classes");
        try (var output = new JarOutputStream(Files.newOutputStream(WORK.resolve("app.jar")));
             var tree = Files.walk(classes)) {
            for (Path file : tree.filter(Files::isRegularFile).sorted().toList()) {
                output.putNextEntry(new JarEntry(classes.relativize(file).toString().replace('\\','/')));
                Files.copy(file, output);
                output.closeEntry();
            }
        }

        var d8 = new ArrayList<>(List.of(java(), "-cp", tools.resolve("lib/d8.jar").toString(),
                "com.android.tools.r8.D8", "--min-api", MIN_API, "--lib", api,
                "--output", "target/apk/dex", "target/apk/app.jar"));
        d8.addAll(jars);
        run(d8);
        assemble(natives);
        run(List.of(exe("zipalign"), "-f", "-P", "16", "4", "target/apk/app.apk", "target/apk/aligned.apk"));
        signDebug();
        System.out.println("Verified " + OUT);
    }

    private static void unpack(Path aar, Path dest) throws IOException {
        try (var zip = new ZipFile(aar.toFile())) {
            for (var entry : Collections.list(zip.entries())) {
                String name = entry.getName();
                if (entry.isDirectory() || !(name.equals("classes.jar") || name.startsWith("res/"))) continue;
                Path path = dest.resolve(name).normalize();
                if (!path.startsWith(dest)) throw new IOException("Invalid AAR entry");
                Files.createDirectories(path.getParent());
                try (var data = zip.getInputStream(entry)) { Files.copy(data, path); }
            }
        }
    }

    private static String compileRes(Path res, String name) throws Exception {
        String out = WORK.resolve(name + ".zip").toString();
        run(List.of(exe("aapt2"), "compile", "--dir", res.toString(), "-o", out));
        return out;
    }

    private static void assemble(Map<String, Path> natives) throws IOException {
        try (var zip = new ZipFile(WORK.resolve("base.apk").toFile());
             var output = new ZipOutputStream(Files.newOutputStream(WORK.resolve("app.apk")));
             var dex = Files.list(WORK.resolve("dex"))) {
            for (var entry : Collections.list(zip.entries())) {
                // Keep uncompressed resources.arsc intact for Android 11 and later.
                output.putNextEntry(entry.getMethod() == ZipEntry.STORED ? entry : new ZipEntry(entry.getName()));
                try (var data = zip.getInputStream(entry)) { data.transferTo(output); }
                output.closeEntry();
            }
            for (var file : dex.sorted().toList()) {
                output.putNextEntry(new ZipEntry(file.getFileName().toString()));
                Files.copy(file, output);
                output.closeEntry();
            }
            for (var n : natives.entrySet()) {
                try (var jar = new ZipFile(n.getValue().toFile());
                     var data = jar.getInputStream(jar.getEntry("libgdx.so"))) {
                    output.putNextEntry(new ZipEntry(n.getKey()));
                    data.transferTo(output);
                    output.closeEntry();
                }
            }
        }
    }

    private static void signDebug() throws Exception {
        Path key = Path.of(System.getProperty("user.home"), ".android", "ushutrace-debug.keystore");
        if (Files.notExists(key)) {
            Files.createDirectories(key.getParent());
            run(List.of(JDK.resolve("keytool" + EXE).toString(), "-genkeypair", "-keyalg", "RSA",
                    "-keysize", "2048", "-validity", "10000", "-keystore", key.toString(),
                    "-alias", "androiddebugkey", "-dname", "CN=Android Debug,O=Android,C=US",
                    "-storepass", "android", "-keypass", "android", "-noprompt"));
        }
        String signer = tools.resolve("lib/apksigner.jar").toString();
        run(List.of(java(), "-jar", signer, "sign", "--ks", key.toString(), "--ks-pass", "pass:android",
                "--out", OUT, "target/apk/aligned.apk"));
        run(List.of(java(), "-jar", signer, "verify", "--verbose", OUT));
    }

    private static String exe(String name) { return tools.resolve(name + EXE).toString(); }
    private static String java() { return JDK.resolve("java" + EXE).toString(); }
    private static void run(List<String> cmd) throws Exception {
        if (new ProcessBuilder(cmd).inheritIO().start().waitFor() != 0)
            throw new IOException("Failed: " + cmd.get(0));
    }
}
