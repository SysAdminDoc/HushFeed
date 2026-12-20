import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.ExceptionHandler;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.MultiDexContainer;
import com.android.tools.smali.dexlib2.iface.TryBlock;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.Reference;
import com.android.tools.smali.dexlib2.iface.reference.TypeReference;

import java.io.File;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Names every method a patched APK does not share with the clean one it was built from, and prints
 * the register evidence for each: how many registers the method declares, and every instruction the
 * two bodies do not have in common.
 *
 * <p>The point of it is the last line of the report. A patch that writes into a register the method
 * never declared assembles happily and only fails when a device verifies the class, so every
 * instruction that was not in the clean body is checked against the register count of the method it
 * landed in. Methods the patch adds outright, which is where a hand-written bridge lives and where
 * the registers are chosen rather than inherited, are checked the same way.
 *
 * <p>Three things this deliberately does not leave to chance:
 *
 * <ul>
 *   <li>A wide instruction names one register and occupies two, so a destination that sets a wide
 *       register counts as reaching one higher than it names. Missing that would let a
 *       {@code const-wide} one short of the ceiling read as safe.
 *   <li>The highest register travels with the rendered line rather than being read back out of the
 *       text, because this app has string constants that look like register names ({@code v4190},
 *       {@code v20200906}) and parsing the text flags five of them.
 *   <li>Absence of evidence is a failure, not a pass. A run that finds no changed methods, or no
 *       added methods of the extension's own, is comparing the wrong pair of files and says so
 *       instead of reporting nothing wrong.
 * </ul>
 *
 * <p>Branch targets and try-block ranges are part of a body's identity here, so a change that only
 * moves a jump or widens an exception range still shows up as a changed method. Whether the result
 * verifies is a question for a verifier, which is the other half of
 * scripts/verify-injected-registers.ps1.
 *
 *   java -cp &lt;cli jar&gt; DexDiff.java &lt;cleanApk&gt; &lt;patchedApk&gt; &lt;reportFile&gt;
 *       &lt;removalAllowlist&gt;
 */
public class DexDiff {

    /** Anything under here is the bundle's own code rather than the host's. */
    private static final String OWN = "Lapp/morphe/";

    private static final class RemovalAllowlist {
        final Set<String> methods = new TreeSet<>();
        final Set<String> dexEntries = new TreeSet<>();
    }

    private static RemovalAllowlist readRemovalAllowlist(File file) throws Exception {
        if (!file.isFile()) throw new IllegalArgumentException("Removal allowlist not found: " + file);
        RemovalAllowlist allowlist = new RemovalAllowlist();
        int lineNumber = 0;
        for (String raw : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
            lineNumber++;
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            Set<String> target;
            String value;
            if (line.startsWith("method ")) {
                target = allowlist.methods;
                value = line.substring("method ".length()).trim();
            } else if (line.startsWith("dex ")) {
                target = allowlist.dexEntries;
                value = line.substring("dex ".length()).trim();
            } else {
                throw new IllegalArgumentException("Invalid removal allowlist line " + lineNumber
                        + ": expected method or dex");
            }
            if (value.isEmpty() || !target.add(value)) {
                throw new IllegalArgumentException("Invalid removal allowlist line " + lineNumber
                        + ": value is empty or duplicated");
            }
        }
        return allowlist;
    }

    /**
     * Every DEX file of an APK by its entry name. The container reads an entry out of the zip
     * again on each getEntry, so each APK is read once here and both passes share the result.
     */
    private static Map<String, DexFile> dexFiles(File apk) throws Exception {
        MultiDexContainer<? extends DexFile> container =
                DexFileFactory.loadDexContainer(apk, Opcodes.getDefault());
        Map<String, DexFile> out = new LinkedHashMap<>();
        for (String entry : container.getDexEntryNames()) out.put(entry, container.getEntry(entry).getDexFile());
        return out;
    }

    /** Signature -> "registerCount:bodyHash", for every method of an APK. */
    private static Map<String, String> fingerprintAll(Map<String, DexFile> apk) throws Exception {
        Map<String, String> out = new HashMap<>(1 << 20);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (DexFile dex : apk.values()) {
            for (ClassDef cd : dex.getClasses()) {
                for (Method m : cd.getMethods()) {
                    MethodImplementation impl = m.getImplementation();
                    StringBuilder body = new StringBuilder();
                    int registers = 0;
                    if (impl != null) {
                        registers = impl.getRegisterCount();
                        for (Instruction i : impl.getInstructions()) body.append(render(i)).append('\n');
                        for (String t : tryBlocks(impl)) body.append(t).append('\n');
                    }
                    digest.reset();
                    byte[] hash = digest.digest(body.toString().getBytes("UTF-8"));
                    StringBuilder hex = new StringBuilder();
                    for (int k = 0; k < 8; k++) hex.append(String.format("%02x", hash[k]));
                    out.put(sig(cd, m), registers + ":" + hex);
                }
            }
        }
        return out;
    }

    /**
     * Signature -> rendered body, for the named methods only. Each one's type problems go in
     * {@code types}, or null for a method the type check couldn't read.
     */
    private static Map<String, List<String>> bodiesOf(Map<String, DexFile> apk, Set<String> wanted,
                                                      Map<String, List<String>> types) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (DexFile dex : apk.values()) {
            for (ClassDef cd : dex.getClasses()) {
                for (Method m : cd.getMethods()) {
                    String s = sig(cd, m);
                    if (!wanted.contains(s)) continue;
                    List<String> body = new ArrayList<>();
                    MethodImplementation impl = m.getImplementation();
                    if (impl != null) {
                        body.add("# registers=" + impl.getRegisterCount());
                        for (Instruction i : impl.getInstructions()) body.add(render(i));
                        body.addAll(tryBlocks(impl));
                    }
                    out.put(s, body);
                    try {
                        types.put(s, TypeFlow.check(m));
                    } catch (RuntimeException unreadable) {
                        types.put(s, null);
                    }
                }
            }
        }
        return out;
    }

    /** Each try block as a line, so an exception range that moved is a body that changed. */
    private static List<String> tryBlocks(MethodImplementation impl) {
        List<String> out = new ArrayList<>();
        for (TryBlock<? extends ExceptionHandler> block : impl.getTryBlocks()) {
            StringBuilder b = new StringBuilder("# try start=").append(block.getStartCodeAddress())
                    .append(" units=").append(block.getCodeUnitCount());
            for (ExceptionHandler handler : block.getExceptionHandlers()) {
                b.append(" catch(").append(handler.getExceptionType())
                        .append(")->").append(handler.getHandlerCodeAddress());
            }
            out.add(b.toString());
        }
        return out;
    }

    private static String sig(ClassDef cd, Method m) {
        StringBuilder b = new StringBuilder(cd.getType()).append("->").append(m.getName()).append('(');
        for (CharSequence p : m.getParameterTypes()) b.append(p);
        return b.append(')').append(m.getReturnType()).toString();
    }

    /** One instruction as text: opcode, registers, branch offset, literal, reference, max register. */
    private static String render(Instruction i) {
        StringBuilder b = new StringBuilder(i.getOpcode().name);
        List<String> regs = new ArrayList<>();
        int maxReg = -1;
        if (i instanceof RegisterRangeInstruction) {
            RegisterRangeInstruction r = (RegisterRangeInstruction) i;
            regs.add("v" + r.getStartRegister() + "..v" + (r.getStartRegister() + r.getRegisterCount() - 1));
            maxReg = r.getStartRegister() + r.getRegisterCount() - 1;
        } else if (i instanceof FiveRegisterInstruction) {
            FiveRegisterInstruction r = (FiveRegisterInstruction) i;
            int n = r.getRegisterCount();
            int[] all = { r.getRegisterC(), r.getRegisterD(), r.getRegisterE(), r.getRegisterF(), r.getRegisterG() };
            for (int k = 0; k < n; k++) { regs.add("v" + all[k]); maxReg = Math.max(maxReg, all[k]); }
        } else if (i instanceof ThreeRegisterInstruction) {
            ThreeRegisterInstruction r = (ThreeRegisterInstruction) i;
            regs.add("v" + r.getRegisterA());
            regs.add("v" + r.getRegisterB());
            regs.add("v" + r.getRegisterC());
            maxReg = Math.max(r.getRegisterA(), Math.max(r.getRegisterB(), r.getRegisterC()));
        } else if (i instanceof TwoRegisterInstruction) {
            TwoRegisterInstruction r = (TwoRegisterInstruction) i;
            regs.add("v" + r.getRegisterA());
            regs.add("v" + r.getRegisterB());
            maxReg = Math.max(r.getRegisterA(), r.getRegisterB());
        } else if (i instanceof OneRegisterInstruction) {
            regs.add("v" + ((OneRegisterInstruction) i).getRegisterA());
            maxReg = ((OneRegisterInstruction) i).getRegisterA();
        }
        // A wide destination names its low half and occupies the pair, so it reaches one higher
        // than it says. Only the destination: dexlib2 does not describe which sources are wide,
        // and guessing there would fail a valid narrow destination sitting above a wide source.
        if (i.getOpcode().setsWideRegister() && i instanceof OneRegisterInstruction) {
            maxReg = Math.max(maxReg, ((OneRegisterInstruction) i).getRegisterA() + 1);
        }
        if (!regs.isEmpty()) b.append(' ').append(String.join(", ", regs));
        if (i instanceof OffsetInstruction) {
            b.append(", ").append(String.format("%+d", ((OffsetInstruction) i).getCodeOffset()));
        }
        if (i instanceof WideLiteralInstruction) {
            b.append(", #").append(((WideLiteralInstruction) i).getWideLiteral());
        }
        if (i instanceof ReferenceInstruction) {
            Reference r = ((ReferenceInstruction) i).getReference();
            if (r != null) b.append(", ").append(r);
        }
        return b.append(" |maxreg=").append(maxReg).toString();
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.err.println("usage: DexDiff <cleanApk> <patchedApk> <reportFile> <removalAllowlist>");
            System.exit(2);
        }
        File clean = new File(args[0]);
        File patched = new File(args[1]);
        File allowlistFile = new File(args[3]);
        RemovalAllowlist allowlist = readRemovalAllowlist(allowlistFile);

        System.out.println("[diff] fingerprinting clean " + clean.getName());
        Map<String, DexFile> cleanDex = dexFiles(clean);
        Map<String, String> before = fingerprintAll(cleanDex);
        Set<String> beforeDexEntries = new TreeSet<>(cleanDex.keySet());
        System.out.println("[diff] " + before.size() + " methods");
        System.out.println("[diff] fingerprinting patched " + patched.getName());
        Map<String, DexFile> patchedDex = dexFiles(patched);
        Map<String, String> after = fingerprintAll(patchedDex);
        Set<String> afterDexEntries = new TreeSet<>(patchedDex.keySet());
        System.out.println("[diff] " + after.size() + " methods");

        Set<String> changed = new TreeSet<>();
        Set<String> added = new TreeSet<>();
        for (Map.Entry<String, String> e : after.entrySet()) {
            String was = before.get(e.getKey());
            if (was == null) added.add(e.getKey());
            else if (!was.equals(e.getValue())) changed.add(e.getKey());
        }
        Set<String> removed = new TreeSet<>();
        for (String k : before.keySet()) if (!after.containsKey(k)) removed.add(k);
        Set<String> removedDexEntries = new TreeSet<>(beforeDexEntries);
        removedDexEntries.removeAll(afterDexEntries);

        Set<String> rejectedRemoved = new TreeSet<>(removed);
        rejectedRemoved.removeAll(allowlist.methods);
        Set<String> rejectedDexEntries = new TreeSet<>(removedDexEntries);
        rejectedDexEntries.removeAll(allowlist.dexEntries);
        Set<String> staleAllowedMethods = new TreeSet<>(allowlist.methods);
        staleAllowedMethods.removeAll(removed);
        Set<String> staleAllowedDexEntries = new TreeSet<>(allowlist.dexEntries);
        staleAllowedDexEntries.removeAll(removedDexEntries);

        Set<String> ownAdded = new TreeSet<>();
        for (String s : added) if (s.startsWith(OWN)) ownAdded.add(s);

        System.out.println("[diff] host methods changed: " + changed.size());
        System.out.println("[diff] methods added: " + added.size()
                + " (" + ownAdded.size() + " under " + OWN + ")");
        System.out.println("[diff] methods removed: " + removed.size()
                + " (rejected " + rejectedRemoved.size() + ")");
        System.out.println("[diff] DEX entries removed: " + removedDexEntries.size()
                + " (rejected " + rejectedDexEntries.size() + ")");

        // A pair of files with nothing between them is not a clean bill of health, it is the wrong
        // pair of files. Both of these were reachable by pointing the run at one APK twice.
        int problems = 0;
        if (changed.isEmpty()) {
            System.out.println("[diff] FAIL: no host method differs, so these two APKs are not a "
                    + "clean build and a patched build of it.");
            problems++;
        }
        if (ownAdded.isEmpty()) {
            System.out.println("[diff] FAIL: the patched APK carries no method under " + OWN
                    + ", so no extension code was added to it.");
            problems++;
        }
        if (!rejectedRemoved.isEmpty()) {
            System.out.println("[diff] FAIL: removed host methods are not allowed:");
            for (String method : rejectedRemoved) System.out.println("[diff]   " + method);
            problems += rejectedRemoved.size();
        }
        if (!rejectedDexEntries.isEmpty()) {
            System.out.println("[diff] FAIL: removed DEX entries are not allowed:");
            for (String entry : rejectedDexEntries) System.out.println("[diff]   " + entry);
            problems += rejectedDexEntries.size();
        }
        if (!staleAllowedMethods.isEmpty() || !staleAllowedDexEntries.isEmpty()) {
            System.out.println("[diff] FAIL: the removal allowlist contains entries this pair did not remove:");
            for (String method : staleAllowedMethods) System.out.println("[diff]   method " + method);
            for (String entry : staleAllowedDexEntries) System.out.println("[diff]   dex " + entry);
            problems += staleAllowedMethods.size() + staleAllowedDexEntries.size();
        }

        System.out.println("[diff] reading both bodies for the changed and added methods");
        // Methods a patch wrote into TikTok's own classes, where a hand-written body's types are
        // the patch's alone. The extension's methods are compiled, so their types are the compiler's.
        Set<String> hostAdded = new TreeSet<>(added);
        hostAdded.removeAll(ownAdded);
        Set<String> wanted = new TreeSet<>(changed);
        wanted.addAll(ownAdded);
        wanted.addAll(hostAdded);
        Map<String, List<String>> beforeTypes = new HashMap<>();
        Map<String, List<String>> afterTypes = new HashMap<>();
        Map<String, List<String>> beforeBodies = bodiesOf(cleanDex, changed, beforeTypes);
        Map<String, List<String>> afterBodies = bodiesOf(patchedDex, wanted, afterTypes);

        PrintWriter report = new PrintWriter(args[2], "UTF-8");
        try {
            report.println("Methods a patched APK does not share with the clean build it came from.");
            report.println("clean:   " + clean.getAbsolutePath());
            report.println("patched: " + patched.getAbsolutePath());
            report.println("removal allowlist: " + allowlistFile.getAbsolutePath());
            report.println("changed=" + changed.size() + " added=" + added.size()
                    + " (own=" + ownAdded.size() + ") removed=" + removed.size()
                    + " removedDex=" + removedDexEntries.size());
            report.println();

            report.println("Removed methods:");
            for (String method : removed) {
                report.println((allowlist.methods.contains(method) ? "  allowed " : "  FAIL    ") + method);
            }
            report.println("Removed DEX entries:");
            for (String entry : removedDexEntries) {
                report.println((allowlist.dexEntries.contains(entry) ? "  allowed " : "  FAIL    ") + entry);
            }
            report.println("Stale removal allowlist entries:");
            for (String method : staleAllowedMethods) report.println("  FAIL    method " + method);
            for (String entry : staleAllowedDexEntries) report.println("  FAIL    dex " + entry);
            report.println();

            int overRegister = 0;
            int unreadable = 0;

            for (String s : changed) {
                List<String> b = beforeBodies.getOrDefault(s, List.of());
                List<String> a = afterBodies.getOrDefault(s, List.of());
                int regsBefore = registersOf(b), regsAfter = registersOf(a);
                report.println("==== " + s);
                report.println("     registers " + regsBefore + " -> " + regsAfter
                        + ", instructions " + Math.max(0, b.size() - 1) + " -> " + Math.max(0, a.size() - 1));
                if (regsAfter < 0 && !a.isEmpty()) {
                    // Nothing to hold the injected lines to. Silently skipping this was a hole:
                    // any method the second pass failed to render passed the check by default.
                    report.println("  !  no register count could be read for this method");
                    unreadable++;
                }
                List<String> onlyAfter = minus(a, b);
                for (String line : minus(b, a)) report.println("  -  " + line);
                for (String line : onlyAfter) {
                    int high = highestRegister(line);
                    boolean bad = high >= 0 && regsAfter >= 0 && high >= regsAfter;
                    if (bad) overRegister++;
                    report.println("  +  " + line + (bad ? "   <<< REGISTER >= registerCount" : ""));
                }
                report.println();
            }

            // The bundle's own methods are where registers are chosen by hand rather than reused
            // from the host, which is exactly where an out-of-range one would come from.
            for (String s : ownAdded) {
                List<String> a = afterBodies.getOrDefault(s, List.of());
                int regsAfter = registersOf(a);
                if (a.isEmpty()) continue;
                List<String> offending = new ArrayList<>();
                for (String line : a) {
                    if (line.startsWith("#")) continue;
                    int high = highestRegister(line);
                    if (high >= 0 && regsAfter >= 0 && high >= regsAfter) offending.add(line);
                }
                if (regsAfter < 0) {
                    report.println("==== added " + s);
                    report.println("  !  no register count could be read for this method");
                    unreadable++;
                }
                if (offending.isEmpty()) continue;
                overRegister += offending.size();
                report.println("==== added " + s);
                report.println("     registers " + regsAfter);
                for (String line : offending) {
                    report.println("  +  " + line + "   <<< REGISTER >= registerCount");
                }
                report.println();
            }

            // Register types: what each changed host method gained over TikTok's own body, and
            // everything wrong in a body a patch wrote into a host class.
            int typeProblems = 0;
            int typeUnread = 0;
            report.println("Register type problems the bundle added (ART rejects the whole class on any of these):");
            Set<String> typed = new TreeSet<>(changed);
            typed.addAll(hostAdded);
            for (String s : typed) {
                List<String> afterList = afterTypes.get(s);
                List<String> beforeList = changed.contains(s) ? beforeTypes.get(s) : List.of();
                if (afterList == null || beforeList == null) {
                    typeUnread++;
                    continue;
                }
                List<String> gained = addedTypeProblems(beforeList, afterList);
                if (gained.isEmpty()) continue;
                typeProblems += gained.size();
                report.println("==== " + (changed.contains(s) ? "" : "added ") + s);
                for (String problem : gained) report.println("  T  " + problem);
            }
            report.println("Register type problems added: " + typeProblems);
            report.println("Methods the type check couldn't read: " + typeUnread);
            report.println();

            report.println("Lines naming a register at or above the method's register count: " + overRegister);
            report.println("Methods whose register count could not be read: " + unreadable);
            System.out.println("[diff] methods whose register count could not be read: " + unreadable);
            System.out.println("[diff] injected lines naming an out-of-range register: " + overRegister);
            System.out.println("[diff] register type problems the bundle added: " + typeProblems
                    + " (over " + typed.size() + " methods, " + typeUnread + " unreadable)");
            if (unreadable != 0) problems++;
            if (overRegister != 0) problems++;
            if (typeProblems != 0) problems++;
        } finally {
            report.close();
        }
        System.out.println("[diff] report written to " + args[2]);
        System.exit(problems == 0 ? 0 : 1);
    }

    /**
     * The register count the body declares, or -1 when the body was not read at all.
     *
     * <p>Zero is a real answer: a static method with no arguments and no locals declares no
     * registers, and R8's synthetic lambda bridges are full of them. Treating zero as "unknown"
     * flagged twenty-one of the bundle's own methods as unreadable when nothing was wrong.
     */
    private static int registersOf(List<String> body) {
        if (body.isEmpty() || !body.get(0).startsWith("# registers=")) return -1;
        return Integer.parseInt(body.get(0).substring("# registers=".length()));
    }

    /** Lines of a that are not in b, counting duplicates. */
    private static List<String> minus(List<String> a, List<String> b) {
        Map<String, Integer> pool = new HashMap<>();
        for (String s : b) pool.merge(s, 1, Integer::sum);
        List<String> out = new ArrayList<>();
        for (String s : a) {
            Integer left = pool.get(s);
            if (left != null && left > 0) pool.put(s, left - 1);
            else if (!s.startsWith("# registers=")) out.add(s);
        }
        return out;
    }

    /** The highest register the instruction touched, read back from the marker render() wrote. */
    private static int highestRegister(String line) {
        int at = line.lastIndexOf("|maxreg=");
        if (at < 0) return -1;
        return Integer.parseInt(line.substring(at + "|maxreg=".length()).trim());
    }

    /** A type problem with its instruction index and register numbers taken out, so a shifted one still matches. */
    private static String typeKey(String problem) {
        return problem.replaceFirst("^\\[\\d+\\] ", "").replaceAll("\\bv\\d+\\b", "v_");
    }

    /** The type problems of [after] that [before] didn't already have, counting duplicates. */
    static List<String> addedTypeProblems(List<String> before, List<String> after) {
        Map<String, Integer> pool = new HashMap<>();
        for (String problem : before) pool.merge(typeKey(problem), 1, Integer::sum);
        List<String> out = new ArrayList<>();
        for (String problem : after) {
            Integer left = pool.get(typeKey(problem));
            if (left != null && left > 0) pool.put(typeKey(problem), left - 1);
            else out.add(problem);
        }
        return out;
    }

    /**
     * The register typing ART's verifier applies, as far as a hook needs it, the twin of the patches
     * tests' BridgeTypeFlow. A hook that hands TikTok an int where it passes a boolean on, or two
     * references meeting where one class is wanted, assembles and applies cleanly and then rejects
     * the whole class on the phone. Run on a host method before and after the bundle changed it,
     * the problems only the patched body has are the ones a patch added.
     *
     * <p>Class hierarchies aren't known here, so two named classes are never judged against each
     * other, and switch and catch edges aren't followed. Both only hide problems, never invent one.
     * The small integers stay apart the way ART keeps them: a boolean goes anywhere an int does,
     * an int into a boolean, byte, short or char parameter fails, and a return of a narrow type
     * takes an int, as ART's return check does.
     */
    static final class TypeFlow {
        private static final String ZERO = "0";
        private static final String ONE = "1";
        private static final String UNSET = "?";
        private static final String CLASH = "!";
        private static final String NEUTRAL = "*";
        private static final String OBJECT = "Ljava/lang/Object;";
        private static final String CONST32 = "#";
        private static final String CONST64 = "##";
        private static final Set<String> INTEGRAL = Set.of("Z", "B", "S", "C", "I");
        private static final Set<String> NARROW = Set.of("Z", "B", "S", "C");
        private static final Set<String> INTERFACES = Set.of("Ljava/lang/CharSequence;", "Ljava/lang/Runnable;",
                "Ljava/lang/Iterable;", "Ljava/util/Collection;", "Ljava/util/List;", "Ljava/util/Map;",
                "Ljava/util/Set;", "Landroid/text/Spanned;");

        private TypeFlow() {
        }

        static List<String> check(Method method) {
            MethodImplementation implementation = method.getImplementation();
            if (implementation == null) return List.of();
            List<Instruction> code = new ArrayList<>();
            for (Instruction instruction : implementation.getInstructions()) code.add(instruction);
            int[] addresses = new int[code.size() + 1];
            Map<Integer, Integer> indexAt = new HashMap<>();
            for (int index = 0; index < code.size(); index++) {
                indexAt.put(addresses[index], index);
                addresses[index + 1] = addresses[index] + code.get(index).getCodeUnits();
            }
            int registers = implementation.getRegisterCount();
            List<String> parameters = new ArrayList<>();
            if (!AccessFlags.STATIC.isSet(method.getAccessFlags())) parameters.add(method.getDefiningClass());
            for (CharSequence parameter : method.getParameterTypes()) parameters.add(parameter.toString());
            String[] entry = new String[registers];
            Arrays.fill(entry, UNSET);
            int slot = registers;
            for (String parameter : parameters) slot -= width(parameter);
            for (String parameter : parameters) {
                if (slot >= 0 && slot < registers) entry[slot] = parameter;
                slot += width(parameter);
            }
            Map<Integer, String[]> states = new HashMap<>();
            Set<String> problems = new LinkedHashSet<>();
            ArrayDeque<Integer> work = new ArrayDeque<>();
            arrive(states, work, code.size(), 0, entry);
            while (!work.isEmpty()) {
                int at = work.removeFirst();
                String[] state = states.get(at).clone();
                Instruction instruction = code.get(at);
                Opcode opcode = instruction.getOpcode();
                String name = opcode.name;
                int[] next = { at + 1 };
                if (opcode == Opcode.NOP) {
                    // nothing
                } else if (name.startsWith("const-string")) {
                    set(state, instruction, "Ljava/lang/String;");
                } else if (opcode == Opcode.CONST_CLASS) {
                    set(state, instruction, "Ljava/lang/Class;");
                } else if (name.startsWith("const")) {
                    String kind = NEUTRAL;
                    if (name.contains("wide")) kind = CONST64;
                    else if (instruction instanceof WideLiteralInstruction) {
                        long value = ((WideLiteralInstruction) instruction).getWideLiteral();
                        kind = value == 0 ? ZERO : value == 1 ? ONE : CONST32;
                    }
                    set(state, instruction, kind);
                } else if (name.startsWith("move-result")) {
                    set(state, instruction, returnTypeBefore(code, at));
                } else if (opcode == Opcode.MOVE_EXCEPTION) {
                    set(state, instruction, "Ljava/lang/Throwable;");
                } else if (name.startsWith("move")) {
                    TwoRegisterInstruction move = (TwoRegisterInstruction) instruction;
                    state[move.getRegisterA()] = state[move.getRegisterB()];
                    if (name.contains("wide")) state[move.getRegisterA() + 1] = state[move.getRegisterB() + 1];
                } else if (opcode == Opcode.RETURN_VOID || opcode == Opcode.THROW) {
                    next = new int[0];
                } else if (name.startsWith("return")) {
                    int register = ((OneRegisterInstruction) instruction).getRegisterA();
                    expect(problems, at, "the return", register, state[register], method.getReturnType(), true);
                    next = new int[0];
                } else if (name.startsWith("iget") || name.startsWith("sget")) {
                    set(state, instruction, ((FieldReference) ((ReferenceInstruction) instruction).getReference()).getType());
                } else if (name.startsWith("iput") || name.startsWith("sput")) {
                    // ART lets any integer into a primitive field.
                } else if (opcode == Opcode.INSTANCE_OF) {
                    set(state, instruction, "Z");
                } else if (opcode == Opcode.ARRAY_LENGTH) {
                    set(state, instruction, "I");
                } else if (opcode == Opcode.CHECK_CAST || opcode == Opcode.NEW_INSTANCE || opcode == Opcode.NEW_ARRAY) {
                    set(state, instruction, ((TypeReference) ((ReferenceInstruction) instruction).getReference()).getType());
                } else if (name.startsWith("invoke")) {
                    checkCall(problems, at, instruction, state);
                } else if (name.startsWith("if-")) {
                    next = new int[] { at + 1, target(code, addresses, indexAt, at) };
                } else if (name.startsWith("goto")) {
                    next = new int[] { target(code, addresses, indexAt, at) };
                } else if (instruction instanceof OneRegisterInstruction) {
                    set(state, instruction, NEUTRAL);
                }
                for (int index : next) arrive(states, work, code.size(), index, state);
            }
            return new ArrayList<>(problems);
        }

        private static int target(List<Instruction> code, int[] addresses, Map<Integer, Integer> indexAt, int at) {
            Integer index = indexAt.get(addresses[at] + ((OffsetInstruction) code.get(at)).getCodeOffset());
            return index == null ? -1 : index;
        }

        private static void arrive(Map<Integer, String[]> states, ArrayDeque<Integer> work, int size, int index,
                                   String[] state) {
            if (index < 0 || index >= size) return;
            String[] known = states.get(index);
            String[] merged = state.clone();
            if (known != null) for (int k = 0; k < merged.length; k++) merged[k] = join(known[k], state[k]);
            if (known == null || !Arrays.equals(merged, known)) {
                states.put(index, merged);
                work.addLast(index);
            }
        }

        private static int width(String type) {
            return type.equals("J") || type.equals("D") ? 2 : 1;
        }

        private static boolean isReference(String type) {
            return type.startsWith("L") || type.startsWith("[");
        }

        /** Whether a value of kind [actual] may be read where [expected] is, by ART's rules. */
        private static boolean fits(String actual, String expected) {
            if (actual.equals(expected)) return true;
            switch (actual) {
                case ZERO:
                    return isReference(expected) || INTEGRAL.contains(expected) || expected.equals("F")
                            || expected.equals(ONE) || expected.equals(CONST32);
                case ONE:
                    return INTEGRAL.contains(expected) || expected.equals("F") || expected.equals(CONST32);
                case CONST32:
                    return expected.equals("B") || expected.equals("S") || expected.equals("C")
                            || expected.equals("I") || expected.equals("F");
                case CONST64:
                    return expected.equals("J") || expected.equals("D");
                case "Z":
                    return INTEGRAL.contains(expected);
                case "B":
                    return expected.equals("S") || expected.equals("I");
                case "S":
                case "C":
                    return expected.equals("I");
                default:
                    return false;
            }
        }

        private static void set(String[] state, Instruction instruction, String type) {
            int register = ((OneRegisterInstruction) instruction).getRegisterA();
            if (register >= state.length) return;
            state[register] = type;
            if ((type.equals("J") || type.equals("D") || type.equals(CONST64)) && register + 1 < state.length) {
                state[register + 1] = type;
            }
        }

        private static String join(String a, String b) {
            if (a.equals(b)) return a;
            if (a.equals(UNSET) || b.equals(UNSET) || a.equals(CLASH) || b.equals(CLASH)) return CLASH;
            if (a.equals(NEUTRAL) || b.equals(NEUTRAL)) return NEUTRAL;
            if (fits(a, b)) return b;
            if (fits(b, a)) return a;
            if ((a.equals("Z") && b.equals(CONST32)) || (a.equals(CONST32) && b.equals("Z"))) return "B";
            if (INTEGRAL.contains(a) && INTEGRAL.contains(b)) return "I";
            if (isReference(a) && isReference(b)) return OBJECT;
            return CLASH;
        }

        private static String returnTypeBefore(List<Instruction> code, int at) {
            if (at == 0 || !(code.get(at - 1) instanceof ReferenceInstruction)) return NEUTRAL;
            Reference reference = ((ReferenceInstruction) code.get(at - 1)).getReference();
            if (reference instanceof MethodReference) return ((MethodReference) reference).getReturnType();
            if (reference instanceof TypeReference) return ((TypeReference) reference).getType();
            return NEUTRAL;
        }

        private static void checkCall(Set<String> problems, int at, Instruction instruction, String[] state) {
            Reference target = ((ReferenceInstruction) instruction).getReference();
            if (!(target instanceof MethodReference)) return;
            MethodReference reference = (MethodReference) target;
            List<Integer> arguments = new ArrayList<>();
            if (instruction instanceof FiveRegisterInstruction) {
                FiveRegisterInstruction five = (FiveRegisterInstruction) instruction;
                int[] all = { five.getRegisterC(), five.getRegisterD(), five.getRegisterE(), five.getRegisterF(),
                        five.getRegisterG() };
                for (int k = 0; k < five.getRegisterCount(); k++) arguments.add(all[k]);
            } else if (instruction instanceof RegisterRangeInstruction) {
                RegisterRangeInstruction range = (RegisterRangeInstruction) instruction;
                for (int k = 0; k < range.getRegisterCount(); k++) arguments.add(range.getStartRegister() + k);
            } else {
                return;
            }
            List<String> parameters = new ArrayList<>();
            if (!instruction.getOpcode().name.startsWith("invoke-static")) parameters.add(reference.getDefiningClass());
            for (CharSequence parameter : reference.getParameterTypes()) parameters.add(parameter.toString());
            int slot = 0;
            for (String parameter : parameters) {
                if (slot >= arguments.size()) break;
                int register = arguments.get(slot);
                if (register < state.length) {
                    expect(problems, at, reference.getName() + "'s argument", register, state[register], parameter, false);
                }
                slot += width(parameter);
            }
        }

        private static void expect(Set<String> problems, int at, String what, int register, String actual,
                                   String expected, boolean returning) {
            String message;
            if (actual.equals(NEUTRAL)) return;
            if (actual.equals(UNSET)) {
                message = "register v" + register + " is not set on every path into " + what;
            } else if (actual.equals(CLASH)) {
                message = "register v" + register + " holds different kinds on the paths into " + what;
            } else if (isReference(expected)) {
                if (actual.equals(ZERO) || ((expected.equals(OBJECT) || INTERFACES.contains(expected)) && isReference(actual))) return;
                if (actual.equals(OBJECT)) {
                    message = "register v" + register + " has type " + actual + " but expected " + expected
                            + ": two references met at a label";
                } else if (isReference(actual)) {
                    return;
                } else {
                    message = "register v" + register + " holds " + actual + " but expected " + expected;
                }
            } else if (fits(actual, expected)) {
                return;
            } else if (returning && ((expected.equals("Z") && actual.equals("B"))
                    || (actual.equals("I") && NARROW.contains(expected)))) {
                return;
            } else {
                message = "register v" + register + " holds " + actual + " but expected " + expected;
            }
            problems.add("[" + at + "] " + what + ": " + message);
        }
    }
}
