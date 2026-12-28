import autograder.Autograder;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class Wrapper {
    private static final String[] KNOWN_LANGS = {
        "arithlang", "varlang", "funclang", "reflang", "forklang", "typelang"
    };

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("autograder")) {
            Autograder.main(args);
            return;
        }

        Class<?> interpreter = findInterpreterClass();
        try {
            Method mainMethod = interpreter.getMethod("main", String[].class);
            mainMethod.invoke(null, (Object) args);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to invoke " + interpreter.getName() + ".main", e);
        }
    }

    private static Class<?> findInterpreterClass() {
        for (String pkg : KNOWN_LANGS) {
            try {
                return Class.forName(pkg + ".Interpreter");
            } catch (ClassNotFoundException ignored) {
            }
        }

        Path srcDir = Paths.get("src");
        if (Files.isDirectory(srcDir)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(srcDir)) {
                for (Path entry : stream) {
                    if (Files.isDirectory(entry) && Files.exists(entry.resolve("Interpreter.java"))) {
                        String pkg = entry.getFileName().toString();
                        try {
                            return Class.forName(pkg + ".Interpreter");
                        } catch (ClassNotFoundException ignored) {
                        }
                    }
                }
            } catch (IOException ignored) {
            }
        }

        throw new IllegalStateException("No language Interpreter class found.");
    }
}