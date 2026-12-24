import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.cert.Certificate;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.*;
import java.util.zip.*;

/**
 * Builds Lifemino on macOS, Linux and Windows. Start it with ./setup.sh or setup.bat.
 *
 *   (nothing)            asks what to build; Enter takes the usual answer
 *   --apk --aab --both   builds without asking; the password comes from LIFEMINO_KEYSTORE_PASSWORD
 *   --install            builds the APK and puts it on the connected phone
 *   --test-key           for automatic tests only: accepts another key and marks the files with TEST
 *
 * A build changes no file that git knows, so the next "git pull" is never refused.
 */
class Setup {
    static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");
    static final boolean MAC = System.getProperty("os.name").toLowerCase().contains("mac");
    static final Path ROOT = Path.of("").toAbsolutePath(), HOME = Path.of(System.getProperty("user.home"));
    static final Path KEY_FOLDER = HOME.resolve("Lifemino-key");
    static final String PLATFORM = "platforms/android-37.1";
    static final BufferedReader IN = new BufferedReader(new InputStreamReader(System.in));
    static boolean asking = true, testKey = false;

    static class Stop extends RuntimeException { Stop(String text) { super(text); } }

    public static void main(String[] args) throws Exception {
        try { run(List.of(args)); }
        catch (Stop stop) { System.out.println("\n  STOPPED  " + stop.getMessage()); System.exit(1); }
    }

    static void run(List<String> args) throws Exception {
        if (!Files.exists(ROOT.resolve("settings.gradle.kts"))) throw new Stop("Please start this from the Lifemino folder.");
        String choice = args.stream().filter(a -> List.of("--apk", "--aab", "--both", "--install").contains(a)).findFirst().map(a -> a.substring(2)).orElse(null);
        asking = choice == null;
        testKey = args.contains("--test-key");

        title("Lifemino: build the app");
        Path sdk = findSdk();
        ok("Java " + Runtime.version().feature());
        ok("Android SDK  " + sdk);
        // Android's own notation: forward slashes work on Windows too.
        Files.writeString(ROOT.resolve("local.properties"), "sdk.dir=" + sdk.toString().replace('\\', '/') + "\n");

        Properties version = new Properties();
        try (var in = Files.newInputStream(ROOT.resolve("version.properties"))) { version.load(in); }
        String name = version.getProperty("versionName").trim();
        int code = Integer.parseInt(version.getProperty("versionCode").trim());

        if (choice == null) {
            System.out.println("\nWhat would you like to build?\n  1) APK      to install on a phone\n  2) AAB      to upload to Google Play\n  3) Both\n  4) Install  build the APK and put it on the phone connected by cable");
            choice = switch (ask("Enter 1-4 [1]: ")) { case "", "1" -> "apk"; case "2" -> "aab"; case "3" -> "both"; case "4" -> "install"; default -> throw new Stop("Please choose 1, 2, 3 or 4."); };
        }
        boolean apk = !choice.equals("aab"), aab = choice.equals("aab") || choice.equals("both");
        Path key = findKey();
        code = checkCode(code, aab, key.resolveSibling("last-aab.txt"));
        System.out.println("\n  Version " + name + ", number " + code + "\n");

        String password = password(key);
        checkFingerprint(key, password);

        List<String> tasks = new ArrayList<>();
        if (apk) tasks.add(":app:assembleRelease");
        if (aab) tasks.add(":app:bundleRelease");
        title("Building. The first time takes several minutes.");
        List<String> command = new ArrayList<>(List.of(ROOT.resolve(WINDOWS ? "gradlew.bat" : "gradlew").toString()));
        command.addAll(tasks);
        command.addAll(List.of("-Plifemino.versionCode=" + code, "--console=plain", "-q"));
        ProcessBuilder build = new ProcessBuilder(command).directory(ROOT.toFile()).inheritIO();
        build.environment().put("JAVA_HOME", System.getProperty("java.home"));
        build.environment().put("LIFEMINO_KEYSTORE", key.toString());
        build.environment().put("LIFEMINO_KEYSTORE_PASSWORD", password);
        if (!WINDOWS) ROOT.resolve("gradlew").toFile().setExecutable(true);
        if (build.start().waitFor() != 0) throw new Stop("The build failed. The reason is in the lines above.");

        Path output = Files.createDirectories(ROOT.resolve("output"));
        Path apkFile = null, aabFile = null;
        if (apk) apkFile = keep("app/build/outputs/apk/release/app-release.apk", output.resolve("Lifemino-" + (testKey ? "TEST-" : "") + name + "-" + code + ".apk"));
        if (aab) aabFile = keep("app/build/outputs/bundle/release/app-release.aab", output.resolve("Lifemino-" + (testKey ? "TEST-" : "") + name + "-" + code + ".aab"));
        if (aab) Files.writeString(key.resolveSibling("last-aab.txt"), String.valueOf(code));

        title("Finished");
        if (apkFile != null) System.out.println("  APK  " + apkFile);
        if (aabFile != null) System.out.println("  AAB  " + aabFile);
        if (choice.equals("install")) install(sdk, apkFile);
    }

    // ---------- Android SDK ----------

    static Path findSdk() throws Exception {
        List<Path> places = new ArrayList<>();
        for (String variable : List.of("ANDROID_HOME", "ANDROID_SDK_ROOT")) if (System.getenv(variable) != null && !System.getenv(variable).isBlank()) places.add(Path.of(System.getenv(variable)));
        Path usual = MAC ? HOME.resolve("Library/Android/sdk") : WINDOWS ? Path.of(Objects.requireNonNullElse(System.getenv("LOCALAPPDATA"), HOME.toString()), "Android", "Sdk") : HOME.resolve("Android/Sdk");
        places.add(usual);
        places.addAll(List.of(Path.of("/opt/android-sdk"), Path.of("/usr/lib/android-sdk"), Path.of("C:/Android/Sdk")));
        Path sdk = places.stream().filter(p -> Files.isDirectory(p.resolve("platform-tools")) || Files.isDirectory(p.resolve("platforms")) || Files.isDirectory(p.resolve("cmdline-tools"))).findFirst().orElse(null);
        if (sdk == null) {
            System.out.println("\nThe Android SDK was not found on this computer.");
            if (!asking || !yes("Download it from Google now? It needs about 500 MB. [Enter = yes, n = no]: ")) throw new Stop("Install Android Studio from https://developer.android.com/studio and start again.");
            sdk = usual;
        }
        if (!Files.isDirectory(sdk.resolve(PLATFORM)) || !Files.isDirectory(sdk.resolve("platform-tools"))) addPackages(sdk);
        return sdk;
    }

    static void addPackages(Path sdk) throws Exception {
        String program = WINDOWS ? "sdkmanager.bat" : "sdkmanager";
        Path manager = sdk.resolve("cmdline-tools/latest/bin").resolve(program);
        if (!Files.exists(manager)) {
            System.out.println("  Downloading Google's command-line tools…");
            String list = new String(URI.create("https://dl.google.com/android/repository/repository2-3.xml").toURL().openStream().readAllBytes(), StandardCharsets.UTF_8);
            var match = java.util.regex.Pattern.compile("commandlinetools-" + (WINDOWS ? "win" : MAC ? "mac" : "linux") + "-(\\d+)_latest\\.zip").matcher(list);
            String file = match.results().max(Comparator.comparingLong(m -> Long.parseLong(m.group(1)))).map(m -> m.group()).orElseThrow(() -> new Stop("Google's download list could not be read."));
            Path target = Files.createDirectories(sdk.resolve("cmdline-tools/latest")).normalize();
            try (var zip = new ZipInputStream(new BufferedInputStream(URI.create("https://dl.google.com/android/repository/" + file).toURL().openStream()))) {
                for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                    Path path = target.resolve(entry.getName().replaceFirst("^cmdline-tools/", "")).normalize();
                    if (!path.startsWith(target)) throw new Stop("The download is damaged.");
                    if (entry.isDirectory()) Files.createDirectories(path); else { Files.createDirectories(path.getParent()); Files.copy(zip, path, StandardCopyOption.REPLACE_EXISTING); if (path.getParent().endsWith("bin")) path.toFile().setExecutable(true); }
                }
            }
        }
        System.out.println("  Installing the parts of the Android SDK that Lifemino needs. Google may ask you to accept its licence: type y and press Enter.");
        ProcessBuilder install = new ProcessBuilder(manager.toString(), "--sdk_root=" + sdk, "platform-tools", PLATFORM.replace('/', ';'), "build-tools;36.0.0").inheritIO();
        install.environment().put("JAVA_HOME", System.getProperty("java.home"));
        if (install.start().waitFor() != 0) throw new Stop("The Android SDK could not be installed.");
    }

    // ---------- version ----------

    /** Google Play wants a new, higher number for each upload. */
    static int checkCode(int code, boolean aab, Path note) throws Exception {
        if (!aab || !Files.exists(note)) return code;
        int last = Integer.parseInt(Files.readString(note).trim());
        if (code > last) return code;
        System.out.println("\nThe number " + last + " was already used for an AAB. Google Play accepts each number only once.");
        if (asking && !yes("Use " + (last + 1) + " this time? [Enter = yes, n = no]: ")) throw new Stop("Raise versionCode in version.properties above " + last + ".");
        return last + 1;
    }

    // ---------- signing key ----------

    static Path findKey() throws Exception {
        String given = System.getenv("LIFEMINO_KEYSTORE");
        for (Path path : Stream.of(given == null || given.isBlank() ? null : Path.of(given), KEY_FOLDER.resolve("lifemino.jks"), ROOT.resolve("signing/lifemino.jks"), HOME.resolve("Downloads/Lifemino-key/lifemino.jks")).filter(Objects::nonNull).toList())
            if (Files.isRegularFile(path)) { ok("Signing key  " + path); return path.toAbsolutePath(); }
        System.out.println("\nThe signing key was not found. It should be here:\n  " + KEY_FOLDER.resolve("lifemino.jks"));
        System.out.println("Without the same key as before, a new version cannot be installed over the old one.\nPut the folder Lifemino-key into your home folder and start again,");
        if (!asking) throw new Stop("Signing key not found.");
        String path = ask("or type or drag the file here: ").replaceAll("^['\"]|['\"]$", "").replace("\\ ", " ");
        // A new key is never made here: it would quietly end all updates.
        if (path.isEmpty() || !Files.isRegularFile(Path.of(path))) throw new Stop("No signing key. No new key was made, on purpose.");
        return Path.of(path).toAbsolutePath();
    }

    static String password(Path key) throws Exception {
        String given = System.getenv("LIFEMINO_KEYSTORE_PASSWORD");
        for (int tries = 0; tries < 3; tries++) {
            String text = given;
            if (text == null || text.isEmpty()) {
                if (!asking) throw new Stop("Set LIFEMINO_KEYSTORE_PASSWORD, or start without --apk, --aab or --both.");
                Console console = System.console();
                // The letters stay invisible. Pasting works, with or without its Enter.
                char[] typed = console == null ? ask("Password of the signing key: ").toCharArray() : console.readPassword("Password of the signing key (it stays invisible): ");
                if (typed == null) throw new Stop("No password.");
                text = new String(typed).strip();
            }
            try { open(key, text); return text; }
            catch (IOException wrong) { System.out.println("  That password does not open the key."); if (given != null) throw new Stop("Wrong password in LIFEMINO_KEYSTORE_PASSWORD."); }
        }
        throw new Stop("Three wrong passwords.");
    }

    static KeyStore open(Path key, String password) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (var in = Files.newInputStream(key)) { store.load(in, password.toCharArray()); }
        return store;
    }

    /** The fingerprint is public. It makes sure that this is the key of the versions already out there. */
    static void checkFingerprint(Path key, String password) throws Exception {
        Certificate certificate = open(key, password).getCertificate("lifemino");
        if (certificate == null) throw new Stop("This file holds no key named lifemino.");
        String mine = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
        String known = Files.readString(ROOT.resolve("scripts/key-fingerprint.txt")).lines().filter(l -> !l.startsWith("#")).findFirst().orElse("").strip();
        if (testKey) { System.out.println("  TEST KEY: this result must not be given to anybody."); return; }
        if (!mine.equals(known)) throw new Stop("This is not the key that Lifemino was signed with before. The result could not be installed over the old app, so nothing was built.");
        ok("It is the right key");
    }

    // ---------- small helpers ----------

    static Path keep(String from, Path to) throws IOException { return Files.copy(ROOT.resolve(from), to, StandardCopyOption.REPLACE_EXISTING); }

    static void install(Path sdk, Path apk) throws Exception {
        Path adb = sdk.resolve("platform-tools").resolve(WINDOWS ? "adb.exe" : "adb");
        System.out.println("\nInstalling on the phone. USB debugging must be on, and the phone may ask for permission.");
        if (new ProcessBuilder(adb.toString(), "install", "-r", apk.toString()).inheritIO().start().waitFor() != 0) throw new Stop("The phone did not take it. The APK itself is fine: " + apk);
    }

    static String ask(String text) throws IOException { System.out.print(text); System.out.flush(); String line = IN.readLine(); return line == null ? "" : line.strip(); }
    static boolean yes(String text) throws IOException { return !ask(text).toLowerCase().startsWith("n"); }
    static void ok(String text) { System.out.println("  OK  " + text); }
    static void title(String text) { System.out.println("\n== " + text + " =="); }
}
