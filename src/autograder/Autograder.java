package autograder;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.io.BufferedReader;
import java.io.FileReader;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

import autograder.AutograderErrorListener.SyntaxError;

/**
 * Reads input test cases from <code>autograder/testcases/</code> sorted by folder.
 * @author CallumLindars
 * 
 * 
*/
public class Autograder {
    public static void main(String[] args){
        System.out.println("===== AUTOGRADER ====\n");

        AutograderReader reader = new AutograderReader();
        String langPkg = reader.getClass().getSuperclass().getPackageName();
        Object eval = createEvaluator(reader, langPkg);
        Object checker = createChecker(langPkg);

        // For each question in the hw
        try {
            DirectoryStream<Path> unsortedQuestionStream = Files.newDirectoryStream(Paths.get("src/autograder/testcases"));
            StreamSupport.stream(unsortedQuestionStream.spliterator(), false).sorted(Comparator.comparing(Path::toString)).forEach(questionPath -> {
                try {
                    if (Files.isRegularFile(questionPath) || isEmptyTestDir(questionPath)) {
                        return; // acts as continue
                    }
                } catch (IOException e) {
                    e.printStackTrace();
                }

                System.out.printf("\nQuestion: %s\n===========\n\n", questionPath.getFileName().toString());

                //For each test file in the question folder
                try (DirectoryStream<Path> testCaseStream = Files.newDirectoryStream(Paths.get(questionPath.toString()))) {
                    for (Path testCasePath : testCaseStream) {
                        if(!testCasePath.toString().endsWith(".test")){
                            continue;
                        }

                        TestSet set = readFile(testCasePath);
                        set.question = questionPath.getFileName().toString();

                        //TODO get scoring
                        runTestSet(set, reader, eval, checker, langPkg);
                    }
                }
                catch (IOException e){
                    e.printStackTrace();
                }
                catch(InvalidTestSizeException e){
                    System.err.println("Incorrect defined question count: " + e.getMessage());
                    e.printStackTrace();
                }

                //TODO print total question score
            });
            unsortedQuestionStream.close();

            //TODO print final score
        }
        catch(IOException e){
            System.err.println("Error reading file: " + e.getMessage());
            e.printStackTrace();
        }
        catch(IndexOutOfBoundsException e){
            System.err.println("Incorrect defined question count: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static Object createEvaluator(AutograderReader reader, String langPkg) {
        try {
            Class<?> evalClass = Class.forName(langPkg + ".Evaluator");
            Class<?> readerClass = reader.getClass().getSuperclass();
            try {
                return evalClass.getConstructor(readerClass).newInstance(reader);
            } catch (NoSuchMethodException e) {
                return evalClass.getDeclaredConstructor().newInstance();
            }
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to initialize " + langPkg + ".Evaluator", e);
        }
    }

    private static Object createChecker(String langPkg) {
        try {
            Class<?> checkerClass = Class.forName(langPkg + ".Checker");
            return checkerClass.getDeclaredConstructor().newInstance();
        } catch (ClassNotFoundException e) {
            return null;
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to initialize " + langPkg + ".Checker", e);
        }
    }

    private static String valueToString(Object val) {
        if (val == null) {
            return null;
        }
        for (Class<?> cls = val.getClass(); cls != null; cls = cls.getSuperclass()) {
            for (Class<?> iface : cls.getInterfaces()) {
                if (Modifier.isPublic(iface.getModifiers())) {
                    try {
                        Method tostring = iface.getMethod("tostring");
                        Object res = tostring.invoke(val);
                        return res != null ? res.toString() : null;
                    } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException ignored) {
                    }
                }
            }
        }
        return val.toString();
    }

    public static boolean isEmptyTestDir(Path path) throws IOException {
        if (Files.isDirectory(path)) {
            try (DirectoryStream<Path> directoryStream = Files.newDirectoryStream(path)) {
                Iterator<Path> it = directoryStream.iterator();
                if(!it.hasNext()) {
                    return true;
                }
                else {
                    while(it.hasNext()){
                        Path file = it.next();
                        if (file.toString().endsWith(".test")) { 
                            return false;
                        }
                    }
                    return true;
                }
            }
        }
        return false; // Not a directory
    }

    /**
     * Run a collection of tests
     * @param set TestSet to run
     * @param reader language reader
     * @param eval language evaluator
     * @param checker optional type checker (may be null)
     * @param langPkg language package name
     */
    private static void runTestSet(TestSet set, AutograderReader reader, Object eval, Object checker, String langPkg){
        //TODO add scoring for questions

        //TODO add breaks/resets/clears for environments
        
        ResultSet results = new ResultSet();
        for(int i = 0; i < set.size(); i++){
            TestResult res = runTest(set.get(i), reader, eval, checker, langPkg);
            res.row = set.get(i).row;
            res.id = set.get(i).id+1;
            results.add(res);
        }

        // If any error show error header
        if(results.hasErrors() || results.hasFails()){
            System.out.printf("*** FAIL: %s %s\n", set.name, set.path);
        }
        // Return early if there are no errors (show passing whole file rather than each test case)
        else{
            System.out.printf("*** PASS: %s %s\n", set.name, set.path);
            return;
        }

        for(int i = 0; i < set.size(); i++){
            TestResult result = results.get(i);

            // Errors
            if(!result.perror.isEmpty() || !result.lerror.isEmpty()){
                System.out.printf("***\tFAIL: %s Test #%s %s:%s\n", set.name, result.id, set.path, result.row);
                for(SyntaxError e : result.lerror){
                    System.out.printf(
                        "***\t\tLexer error: %d:%d: %s%n",
                        e.line(),
                        e.column(),
                        e.message()
                    );
                }
                for(SyntaxError e : result.perror){
                    System.out.printf(
                        "***\t\tParser error: %d:%d: %s%n",
                        e.line(),
                        e.column(),
                        e.message()
                    );
                }
                if(result.note != null){
                    System.out.printf("***\t\tNote: %s\n", result.note.toString().replace("\n", "\n***\t\t"));
                }
            }

            // If incorrect display student and correct solution + note if available
            else if(!result.correct){
                System.out.printf("***\tFAIL: %s:%s\n", set.path, result.row);
                if(result.studentResponse != null){
                    System.out.printf("***\tStudent Solution: %s\n", formatMultiline(result.studentResponse));
                }
                if(result.correctResponse != null && result.correctResponse.startsWith("re:")){
                    System.out.printf("***\tCorrect Solution: \n***\t\tSatisfies: %s\n", formatMultiline(result.correctResponse.substring(3).strip()));
                }
                else if(result.correctResponse != null){
                    System.out.printf("***\tCorrect Solution: %s\n", formatMultiline(result.correctResponse));
                }
                if(result.failedChecks != null){
                    System.out.printf("***\tFailed Checks: %s\n", formatMultiline(result.failedChecks));
                }
                if(result.note != null){
                    System.out.printf("***\n***\t\tNote: %s\n", formatMultiline(result.note));
                }
            }

            else if(result.correct){
                System.out.printf("***\tPASS: %s:%s\n", set.path, result.row);
            }

            else{
                System.err.println("Tell Callum to fix this...");
            }
        }
    }

    private static String formatMultiline(String s) {
        return s.replace("\n", "\n***\t\t");
    }

    /**
     * Run an individual test
     * @param t Individual test to run
     * @param reader language reader
     * @param eval language evaluator
     * @param checker optional type checker (may be null)
     * @param langPkg language package name
     * @return TestResult with results from the test
     */
    private static TestResult runTest(Test t, AutograderReader reader, Object eval, Object checker, String langPkg){
        List<AutograderErrorListener.SyntaxError> parserErrors = new ArrayList<>();
        List<AutograderErrorListener.SyntaxError> lexerErrors = new ArrayList<>();

        Boolean correct = false;
        Object val = null;
        String valStr = null;
        String failedChecks = null;
        Object p = null;
        Object exp = null;
        try {
            try {
                for(String input : t.input){
                    p = reader.parse(input);
                }
            } finally {
                lexerErrors.addAll(reader.lexerErrorListener.getErrors());
                parserErrors.addAll(reader.parserErrorListener.getErrors());

                reader.lexerErrorListener.clearErrors();
                reader.parserErrorListener.clearErrors();
            }

            if(!lexerErrors.isEmpty() || !parserErrors.isEmpty()) {
                return new TestResult(false, lexerErrors, parserErrors, null, t.solution, t.note, t.checks);
            }
            if(p == null) return new TestResult(correct, lexerErrors, parserErrors, null, t.solution, t.note, t.checks);
            Method expMethod = p.getClass().getMethod("e");
            exp = expMethod.invoke(p);
            if(exp == null) return new TestResult(correct, lexerErrors, parserErrors, null, t.solution, t.note, t.checks);

            boolean outputPassed = true;
            if(t.solution != null){
                if(checker != null){
                    Method checkMethod = checker.getClass().getMethod("check", p.getClass());
                    Object type = checkMethod.invoke(checker, p);
                    Class<?> errorTClass = Class.forName(langPkg + ".Type$ErrorT");
                    if(errorTClass.isInstance(type)){
                        val = type;
                    }
                }
                if(val == null){
                    Method valueOfMethod = eval.getClass().getMethod("valueOf", p.getClass());
                    val = valueOfMethod.invoke(eval, p);
                }

                valStr = valueToString(val);
                outputPassed = matchesOutput(t.solution, valStr, p, exp, val);
            }

            boolean checksPassed = true;
            if(t.checks != null){
                checksPassed = runChecks(t.checks, p, exp, val);
                if(!checksPassed){
                    failedChecks = t.checks;
                }
            }

            correct = (t.solution != null || t.checks != null) && outputPassed && checksPassed;
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            valStr = cause.toString();
            if(t.solution != null){
                boolean outputPassed = matchesOutput(t.solution, valStr, p, exp, val);
                boolean checksPassed = t.checks == null || runChecks(t.checks, p, exp, val);
                if(!checksPassed){
                    failedChecks = t.checks;
                }
                correct = outputPassed && checksPassed;
            }
        } catch (NullPointerException | ReflectiveOperationException e) {
            valStr = e.toString();
        }
        return new TestResult(correct, lexerErrors, parserErrors, valStr, t.solution, t.note, failedChecks);
    }

    private static boolean matchesRegex(String valStr, String rex) {
        return valStr != null && Pattern.compile(rex, Pattern.DOTALL).matcher(valStr).matches();
    }

    private static String normalizeLineIndents(String s) {
        if (s == null) {
            return null;
        }
        return s.replace("\r\n", "\n").replaceAll("(?m)^[ \\t]+|[ \\t]+$", "");
    }

    private static boolean matchesOutput(String solution, String valStr, Object prog, Object exp, Object val) {
        if (valStr == null || solution == null) {
            return false;
        }
        if (solution.startsWith("re:")) {
            String rex = solution.substring(3).strip();
            return matchesRegex(valStr, rex) || matchesRegex(normalizeLineIndents(valStr), rex);
        }

        if (!solution.contains("{{re:") && !solution.contains("{{java:")) {
            return valStr.equals(solution)
                    || normalizeLineIndents(valStr).equals(normalizeLineIndents(solution));
        }

        try {
            List<OutputSegment> segments = parseOutputSegments(solution);
            boolean hasRegex = false;
            for (OutputSegment seg : segments) {
                if (seg.kind == SegmentKind.REGEX) {
                    hasRegex = true;
                    break;
                }
            }

            if (!hasRegex) {
                StringBuilder expected = new StringBuilder();
                for (OutputSegment seg : segments) {
                    if (seg.kind == SegmentKind.LITERAL) {
                        expected.append(seg.content);
                    } else if (seg.kind == SegmentKind.JAVA) {
                        Object res = evalJavaCall(seg.content, prog, exp, val);
                        expected.append(res != null ? valueToString(res) : "null");
                    }
                }
                String expectedStr = expected.toString();
                return valStr.equals(expectedStr)
                        || normalizeLineIndents(valStr).equals(normalizeLineIndents(expectedStr));
            }

            StringBuilder pattern = new StringBuilder();
            boolean atLineStart = true;
            for (int i = 0; i < segments.size(); i++) {
                OutputSegment seg = segments.get(i);
                boolean atEnd = (i == segments.size() - 1);
                if (seg.kind == SegmentKind.REGEX) {
                    String rx = normalizeSegmentIndents(seg.content, atLineStart, atEnd);
                    pattern.append(rx);
                    atLineStart = seg.content.endsWith("\n");
                } else {
                    String text = seg.content;
                    if (seg.kind == SegmentKind.JAVA) {
                        Object res = evalJavaCall(seg.content, prog, exp, val);
                        text = res != null ? valueToString(res) : "null";
                    }
                    String norm = normalizeSegmentIndents(text, atLineStart, atEnd);
                    pattern.append(Pattern.quote(norm));
                    atLineStart = text.endsWith("\n");
                }
            }
            return matchesRegex(normalizeLineIndents(valStr), pattern.toString());
        } catch (ReflectiveOperationException e) {
            e.printStackTrace();
            return false;
        }
    }

    private static String normalizeSegmentIndents(String s, boolean atLineStart, boolean atEnd) {
        String res = s.replace("\r\n", "\n");
        if (atLineStart) {
            res = res.replaceFirst("^[ \\t]+", "");
        }
        res = res.replaceAll("[ \\t]+\\n", "\n");
        res = res.replaceAll("\\n[ \\t]+", "\n");
        if (atEnd) {
            res = res.replaceFirst("[ \\t]+$", "");
        }
        return res;
    }

    private enum SegmentKind { LITERAL, REGEX, JAVA }

    private record OutputSegment(SegmentKind kind, String content) {}

    private static List<OutputSegment> parseOutputSegments(String template) {
        List<OutputSegment> segments = new ArrayList<>();
        int idx = 0;
        while (idx < template.length()) {
            int nextRe = template.indexOf("{{re:", idx);
            int nextJava = template.indexOf("{{java:", idx);
            int start;
            SegmentKind kind;
            int prefixLen;
            if (nextRe != -1 && (nextJava == -1 || nextRe < nextJava)) {
                start = nextRe;
                kind = SegmentKind.REGEX;
                prefixLen = 5;
            } else if (nextJava != -1) {
                start = nextJava;
                kind = SegmentKind.JAVA;
                prefixLen = 7;
            } else {
                segments.add(new OutputSegment(SegmentKind.LITERAL, template.substring(idx)));
                break;
            }

            if (start > idx) {
                segments.add(new OutputSegment(SegmentKind.LITERAL, template.substring(idx, start)));
            }

            int close = findClosingDoubleBrace(template, start + prefixLen);
            if (close == -1) {
                segments.add(new OutputSegment(SegmentKind.LITERAL, template.substring(start)));
                break;
            }
            segments.add(new OutputSegment(kind, template.substring(start + prefixLen, close).strip()));
            idx = close + 2;
        }
        return segments;
    }

    private static int findClosingDoubleBrace(String s, int fromIdx) {
        boolean inQuotes = false;
        for (int i = fromIdx; i < s.length() - 1; i++) {
            char c = s.charAt(i);
            if (c == '"' && !isEscaped(s, i)) {
                inQuotes = !inQuotes;
            } else if (!inQuotes && c == '}' && s.charAt(i + 1) == '}') {
                return i;
            }
        }
        return -1;
    }

    private static boolean isEscaped(String s, int idx) {
        int backslashes = 0;
        for (int i = idx - 1; i >= 0 && s.charAt(i) == '\\'; i--) {
            backslashes++;
        }
        return (backslashes % 2) == 1;
    }

    /**
     * Turns a file path into a TestSet
     * @param file file to read
     * @return TestSet based on file read
     * @throws IOException
     */
    private static TestSet readFile(Path file) throws IOException, IndexOutOfBoundsException, InvalidTestSizeException{
        try (BufferedReader br = new BufferedReader(new FileReader(file.toFile()))) {
            String[] metadata = new String[2];
            int row = 3;

            String name = br.readLine().split("::")[1].strip();
            int numTests = Integer.parseInt(br.readLine().split("::")[1].strip());

            metadata[0] = name;
            metadata[1] = Integer.toString(numTests);

            List<String>[] inputs = new ArrayList[numTests];
            String[] outputs = new String[numTests];
            String[] checks = new String[numTests];
            String[] notes = new String[numTests];
            int[] weights = new int[numTests];
            int[] locations = new int[numTests];
            List<Integer> clears = new ArrayList<>();

            for(int i = 0; i < numTests; i++){
                inputs[i] = new ArrayList<String>();
            }

            String text = br.readLine();
            int i = -1;
            int[] rowRef = new int[] { row };
            while(text != null) {
                if(text.strip().startsWith("//")){
                    text = br.readLine();
                    rowRef[0]++;
                    continue;
                }
                String[] line = stripLineComment(text.strip()).split("::", 2);
                switch (line[0].strip()) {
                    case "input":
                        String[] test_inputs = line[1].strip().split(",");
                        for(String input : test_inputs){
                            inputs[i].add(input);
                        }
                        break;
                    case "output":
                        String output = line[1].strip();
                        String prefix = "";
                        if (output.startsWith("re:")) {
                            String rest = output.substring(3).strip();
                            if (rest.startsWith("\"")) {
                                prefix = "re:";
                                output = rest;
                            }
                        }

                        if (!output.startsWith("\"")) {
                            outputs[i] = output;
                            break;
                        }

                        outputs[i] = prefix + readQuotedBlock(output, br, rowRef);
                        break;
                    case "checks":
                        String checkVal = line[1].strip();
                        if (checkVal.startsWith("\"")) {
                            checks[i] = readQuotedBlock(checkVal, br, rowRef);
                        } else {
                            checks[i] = checkVal;
                        }
                        break;
                    case "weight":
                        weights[i] = Integer.parseInt(line[1].strip());
                        break;
                    case "note":
                        String note = line[1].strip();
                        if (note.startsWith("\"")) {
                            notes[i] = readQuotedBlock(note, br, rowRef);
                        } else {
                            notes[i] = note;
                        }
                        break;

                    case "test":
                        i++;
                        locations[i] = rowRef[0];
                        break;

                    case "":
                        break;

                    case "clear":
                        clears.add(i);
                        break;
                
                    default:
                        System.err.println("Invalid Test Format");
                }
                text = br.readLine();
                rowRef[0]++;
            }

            if(inputs[numTests-1].isEmpty()){
                throw new InvalidTestSizeException("Number of tests is smaller than specified.");
            }

            TestSet set = new TestSet(name);
            set.path = file.toString();

            for(int j = 0; j < numTests; j++){
                set.add(new Test(j, inputs[j], outputs[j], checks[j], notes[j], locations[j], weights[j]));
            }

            set.clears = clears;

            return set;
        }
    }

    private static String stripLineComment(String text) {
        boolean inQuotes = false;
        for (int i = 0; i < text.length() - 1; i++) {
            char c = text.charAt(i);
            if (c == '"' && !isEscaped(text, i)) {
                inQuotes = !inQuotes;
            } else if (!inQuotes && c == '/' && text.charAt(i + 1) == '/') {
                return text.substring(0, i);
            }
        }
        return text;
    }

    /**
     * Reads a quoted single-line or multiline block starting with `"`, supporting `\"` escapes.
     * Preserves relative indentation across continuation lines for display.
     */
    private static String readQuotedBlock(String firstLine, BufferedReader br, int[] rowRef) throws IOException {
        StringBuilder sb = new StringBuilder();
        String current = firstLine.substring(1); // skip opening quote
        boolean closed = false;

        while (true) {
            for (int idx = 0; idx < current.length(); idx++) {
                char c = current.charAt(idx);
                if (c == '"') {
                    if (isEscaped(current, idx)) {
                        sb.setCharAt(sb.length() - 1, '"');
                    } else {
                        closed = true;
                        break;
                    }
                } else {
                    sb.append(c);
                }
            }
            if (closed) {
                break;
            }
            String nextLine = br.readLine();
            if (nextLine == null) {
                break;
            }
            rowRef[0]++;
            sb.append('\n');
            current = nextLine;
        }

        return dedentForDisplay(sb.toString());
    }

    private static String dedentForDisplay(String raw) {
        if (!raw.contains("\n")) {
            return raw;
        }
        if (raw.startsWith("\n")) {
            String trimmed = raw.substring(1);
            int lastNewline = trimmed.lastIndexOf('\n');
            if (lastNewline != -1 && trimmed.substring(lastNewline + 1).isBlank()) {
                trimmed = trimmed.substring(0, lastNewline);
            }
            return trimmed.stripIndent();
        }
        String[] lines = raw.split("\n", -1);
        int minIndent = Integer.MAX_VALUE;
        for (int i = 1; i < lines.length; i++) {
            if (!lines[i].isBlank()) {
                int indent = 0;
                while (indent < lines[i].length() && (lines[i].charAt(indent) == ' ' || lines[i].charAt(indent) == '\t')) {
                    indent++;
                }
                minIndent = Math.min(minIndent, indent);
            }
        }
        if (minIndent == Integer.MAX_VALUE || minIndent == 0) {
            return raw;
        }
        StringBuilder sb = new StringBuilder(lines[0]);
        for (int i = 1; i < lines.length; i++) {
            sb.append('\n');
            if (lines[i].length() >= minIndent) {
                sb.append(lines[i].substring(minIndent));
            } else {
                sb.append(lines[i].stripLeading());
            }
        }
        return sb.toString();
    }
    
    /**
     * Individual Test 
     */
    public static class Test {
        int id, row, weight;
        String solution, checks, note;
        List<String> input;

        public Test(int id, List<String> input, String solution, String checks, String note, int loc, int weight){
            this.id = id;
            this.input = input;
            this.solution = solution;
            this.checks = checks;
            this.note = note;
            this.row = loc;
            this.weight = weight;
        }

        @Override 
        public String toString(){
            return String.format("Test ID: %s, Test Input: %s, Expected Solution: %s, Checks: %s, Notes: %s", id, input, solution, checks, note);
        }
    }

    /**
     * Collection of Tests
     */
    public static class TestSet {
        String name;
        String path;
        String question;
        List<Integer> clears;
        List<Test> tests = new ArrayList<Test>();

        public TestSet(String name){
            this.name = name;
        }

        @Override 
        public String toString(){
            return tests.toString();
        }

        public void add(Test t){
            tests.add(t);
        }

        public Test get(int i){
            return tests.get(i);
        }

        public int size(){
            return tests.size();
        }
    }

    /**
     * Result of Test run
     */
    public static class TestResult {
        Boolean correct;
        List<SyntaxError> lerror, perror;
        int row, id;
        String studentResponse, correctResponse, note, failedChecks;

        public TestResult(Boolean correct, List<SyntaxError> lerror, List<SyntaxError> perror, String sr, String cr, String note, String failedChecks){
            this.correct = correct;
            this.lerror = lerror;
            this.perror = perror;
            studentResponse = sr;
            correctResponse = cr;
            this.note = note;
            this.failedChecks = failedChecks;
        }

        @Override
        public String toString() {
            return "Test Result: " + correct.toString() + note;
        }
    }

    public static class ResultSet {
        List<TestResult> list = new ArrayList<>();

        public void add(TestResult t){
            list.add(t);
        }

        public Boolean hasErrors(){
            for(TestResult t : list){
                if(!t.perror.isEmpty()){
                    return true;
                }
                if(!t.lerror.isEmpty()){
                    return true;
                }
            }
            return false;
        }

        public Boolean hasFails(){
            for(TestResult t : list){
                if(!t.correct){
                    return true;
                }
            }
            return false;
        }

        public TestResult get(int i){
            return list.get(i);
        }

        @Override 
        public String toString(){
            return list.toString();
        }
    }

    public static class InvalidTestSizeException extends Exception {
        InvalidTestSizeException(String msg){
            super(msg);
        }
    }

    /**
     * Evaluates a `checks::` boolean expression of Java method calls using `&&`, `||`, `!`, and `(...)`.
     * Call syntax: `methodName(arg1, arg2, ...)`.
     * Receiver defaults to `prog.e()` (fallback `prog`); bare `p`, `e`, `val` resolve to Program, Exp, Value.
     */
    public static Boolean runChecks(String checksExpr, Object prog, Object exp, Object val) {
        String expr = checksExpr.strip();
        if (expr.isEmpty()) {
            return false;
        }
        try {
            return evalChecksExpr(expr, prog, exp, val);
        } catch (ReflectiveOperationException | IllegalArgumentException e) {
            //e.printStackTrace();
            return false;
        }
    }

    private static boolean evalChecksExpr(String expr, Object prog, Object exp, Object val)
            throws ReflectiveOperationException {
        expr = expr.strip();
        if (expr.isEmpty()) {
            return false;
        }

        int orIdx = findTopLevelOp(expr, "||");
        if (orIdx != -1) {
            return evalChecksExpr(expr.substring(0, orIdx), prog, exp, val)
                    || evalChecksExpr(expr.substring(orIdx + 2), prog, exp, val);
        }

        int andIdx = findTopLevelOp(expr, "&&");
        if (andIdx != -1) {
            return evalChecksExpr(expr.substring(0, andIdx), prog, exp, val)
                    && evalChecksExpr(expr.substring(andIdx + 2), prog, exp, val);
        }

        if (expr.startsWith("!")) {
            return !evalChecksExpr(expr.substring(1), prog, exp, val);
        }

        if (hasOuterParens(expr)) {
            return evalChecksExpr(expr.substring(1, expr.length() - 1), prog, exp, val);
        }

        Object result = evalJavaCall(expr, prog, exp, val);
        return !(result instanceof Boolean) || (Boolean) result;
    }

    /**
     * Evaluates a single Java call `func(arg1, arg2, ...)` against `exp` (fallback `prog`).
     * Used by both `checks::` and inline `{{java:...}}` in `output::`.
     */
    public static Object evalJavaCall(String callExpr, Object prog, Object exp, Object val)
            throws ReflectiveOperationException {
        callExpr = callExpr.strip();
        int openParen = callExpr.indexOf('(');
        if (openParen <= 0 || !callExpr.endsWith(")")) {
            throw new IllegalArgumentException("Expected method call syntax func(arg1, ...): " + callExpr);
        }

        String func = callExpr.substring(0, openParen).strip();
        String argsBody = callExpr.substring(openParen + 1, callExpr.length() - 1).strip();
        List<ArgToken> argTokens = parseCallArgs(argsBody, prog, exp, val);

        InvocationResult res = invokeOnTarget(exp, func, argTokens);
        if (!res.invoked()) {
            res = invokeOnTarget(prog, func, argTokens);
        }
        if (!res.invoked()) {
            throw new NoSuchMethodException(func + " with " + argTokens.size() + " arg(s)");
        }
        return res.value();
    }

    private record ArgToken(boolean isObjectRef, Object refValue, boolean isQuoted, String rawText) {}

    private record InvocationResult(boolean invoked, Object value) {}

    private static List<ArgToken> parseCallArgs(String argsBody, Object prog, Object exp, Object val) {
        List<ArgToken> tokens = new ArrayList<>();
        if (argsBody.isEmpty()) {
            return tokens;
        }

        int start = 0;
        int depth = 0;
        boolean inQuotes = false;
        for (int i = 0; i <= argsBody.length(); i++) {
            boolean atEnd = (i == argsBody.length());
            char c = atEnd ? ',' : argsBody.charAt(i);
            if (!atEnd && c == '"' && !isEscaped(argsBody, i)) {
                inQuotes = !inQuotes;
            } else if (!inQuotes) {
                if (!atEnd && c == '(') {
                    depth++;
                } else if (!atEnd && c == ')') {
                    depth--;
                } else if (depth == 0 && (atEnd || c == ',')) {
                    String raw = argsBody.substring(start, i).strip();
                    tokens.add(toArgToken(raw, prog, exp, val));
                    start = i + 1;
                }
            }
        }
        return tokens;
    }

    private static ArgToken toArgToken(String raw, Object prog, Object exp, Object val) {
        if (raw.length() >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
            String unquoted = raw.substring(1, raw.length() - 1).replace("\\\"", "\"");
            return new ArgToken(false, null, true, unquoted);
        }
        if (raw.equals("p")) {
            return new ArgToken(true, prog, false, raw);
        }
        if (raw.equals("e")) {
            return new ArgToken(true, exp, false, raw);
        }
        if (raw.equals("val")) {
            return new ArgToken(true, val, false, raw);
        }
        if (raw.equals("null")) {
            return new ArgToken(true, null, false, raw);
        }
        return new ArgToken(false, null, false, raw);
    }

    private static int findTopLevelOp(String expr, String op) {
        int depth = 0;
        boolean inQuotes = false;
        for (int i = 0; i <= expr.length() - op.length(); i++) {
            char c = expr.charAt(i);
            if (c == '"' && !isEscaped(expr, i)) {
                inQuotes = !inQuotes;
            } else if (!inQuotes) {
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    depth--;
                } else if (depth == 0 && expr.startsWith(op, i)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static boolean hasOuterParens(String expr) {
        if (!expr.startsWith("(") || !expr.endsWith(")")) {
            return false;
        }
        int depth = 0;
        boolean inQuotes = false;
        for (int i = 0; i < expr.length(); i++) {
            char c = expr.charAt(i);
            if (c == '"' && !isEscaped(expr, i)) {
                inQuotes = !inQuotes;
            } else if (!inQuotes) {
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    depth--;
                    if (depth == 0 && i < expr.length() - 1) {
                        return false;
                    }
                }
            }
        }
        return depth == 0;
    }

    private static InvocationResult invokeOnTarget(Object target, String func, List<ArgToken> argTokens)
            throws InvocationTargetException, IllegalAccessException {
        if (target == null) {
            return new InvocationResult(false, null);
        }
        Class<?> targetClass = target.getClass();

        // Match fixed-arity overloads first, then Java varargs methods (e.g., myFun(String...)).
        for (boolean matchVarArgs : new boolean[] { false, true }) {
            for (Method candidate : targetClass.getMethods()) {
                if (!candidate.getName().equals(func) || candidate.isVarArgs() != matchVarArgs) {
                    continue;
                }
                Object[] invokeArgs = tryConvertArgs(candidate, argTokens);
                if (invokeArgs != null) {
                    // invokeArgs is Object[] so Method.invoke(Object, Object...) spreads elements across parameters.
                    return new InvocationResult(true, candidate.invoke(target, invokeArgs));
                }
            }
        }
        return new InvocationResult(false, null);
    }

    private static Object[] tryConvertArgs(Method m, List<ArgToken> argTokens) {
        Class<?>[] paramTypes = m.getParameterTypes();
        int argCount = argTokens.size();
        if (!m.isVarArgs()) {
            if (paramTypes.length != argCount) {
                return null;
            }
            Object[] converted = new Object[argCount];
            for (int i = 0; i < argCount; i++) {
                ArgToken tok = argTokens.get(i);
                if (!canConvertArg(paramTypes[i], tok)) {
                    return null;
                }
                converted[i] = convertArg(paramTypes[i], tok);
            }
            return converted;
        }

        int fixedCount = paramTypes.length - 1;
        if (argCount < fixedCount) {
            return null;
        }
        Object[] converted = new Object[paramTypes.length];
        for (int i = 0; i < fixedCount; i++) {
            ArgToken tok = argTokens.get(i);
            if (!canConvertArg(paramTypes[i], tok)) {
                return null;
            }
            converted[i] = convertArg(paramTypes[i], tok);
        }

        // Pack trailing args into the varargs array element expected by Method.invoke.
        Class<?> elemType = paramTypes[fixedCount].getComponentType();
        int varargLen = argCount - fixedCount;
        Object varargArray = java.lang.reflect.Array.newInstance(elemType, varargLen);
        for (int i = 0; i < varargLen; i++) {
            ArgToken tok = argTokens.get(fixedCount + i);
            if (!canConvertArg(elemType, tok)) {
                return null;
            }
            java.lang.reflect.Array.set(varargArray, i, convertArg(elemType, tok));
        }
        converted[fixedCount] = varargArray;
        return converted;
    }

    private static boolean canConvertArg(Class<?> pt, ArgToken tok) {
        if (tok.isObjectRef()) {
            if (tok.refValue() == null) {
                return !pt.isPrimitive();
            }
            return pt.isInstance(tok.refValue());
        }
        if (pt == String.class || pt == CharSequence.class || pt == Object.class) {
            return true;
        }
        if (tok.isQuoted()) {
            return false;
        }
        try {
            if (pt == int.class || pt == Integer.class) {
                Integer.parseInt(tok.rawText());
                return true;
            }
            if (pt == long.class || pt == Long.class) {
                Long.parseLong(tok.rawText());
                return true;
            }
            if (pt == double.class || pt == Double.class) {
                Double.parseDouble(tok.rawText());
                return true;
            }
            if (pt == boolean.class || pt == Boolean.class) {
                return tok.rawText().equalsIgnoreCase("true") || tok.rawText().equalsIgnoreCase("false");
            }
        } catch (NumberFormatException ignored) {
        }
        return false;
    }

    private static Object convertArg(Class<?> pt, ArgToken tok) {
        if (tok.isObjectRef()) {
            return tok.refValue();
        }
        if (pt == String.class || pt == CharSequence.class || pt == Object.class) {
            return tok.rawText();
        }
        if (pt == int.class || pt == Integer.class) {
            return Integer.parseInt(tok.rawText());
        }
        if (pt == long.class || pt == Long.class) {
            return Long.parseLong(tok.rawText());
        }
        if (pt == double.class || pt == Double.class) {
            return Double.parseDouble(tok.rawText());
        }
        if (pt == boolean.class || pt == Boolean.class) {
            return Boolean.parseBoolean(tok.rawText());
        }
        return null;
    }
}

