import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.MultiDexContainer;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.Reference;
import com.android.tools.smali.dexlib2.iface.reference.TypeReference;

import java.io.File;
import java.io.PrintStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * PatchedReferenceCheck [--reachable-only] <stock.apk> <patched.apk> [report.txt]
 *
 * Every method and field reference a patched build's code has that the same stock method didn't (the hooks the
 * patches emit and the extension's own classes) has to resolve against the patched APK's classes: the owner, or a
 * class or interface above it, declares that member with that signature. A hook that names a member the target
 * build renamed (48.3.3's UiStateViewAssem.b8() left in the 48.4.2 chat composer hook) compiles, applies, passes
 * every fingerprint and only fails when ART runs it, with NoSuchMethodError. A chain that reaches a framework class
 * is left to the boot classpath, as is any framework-owned reference. Exits 1 and prints one line per unresolved
 * reference, with the method that holds it.
 *
 * --reachable-only checks the extension's methods only where this build's hooks can reach them, for TikTok Lite:
 * it carries the whole TikTok extension, whose TikTok-only classes name TikTok classes Lite doesn't have and never
 * run there. From every stock class's code (the hooks), a call reaches the extension method it resolves to, any
 * use of an extension class runs its static initializer, and a new-instance reaches every instance method of the
 * class (overrides, and what the framework calls back); an extension Activity, Service, receiver, provider or
 * Application is reached whole. A class only loaded by name through reflection isn't followed. A reached
 * reference to a class Lite lacks still passes behind a LinkageError catch or a presence check by name; an
 * instanceof, cast, new or class literal needs that check in its own method (see guarded).
 */
public class PatchedReferenceCheck {
    private static final String[] FRAMEWORK = {"Landroid/", "Ljava/", "Ljavax/", "Ldalvik/", "Lorg/json/", "Lorg/w3c/",
            "Lorg/xml/", "Lorg/xmlpull/", "Lorg/apache/http/", "Lsun/", "Llibcore/", "Lcom/android/internal/", "Lorg/ccil/"};
    private static final Set<String> OBJECT_METHODS = Set.of("equals", "hashCode", "toString", "getClass", "notify",
            "notifyAll", "wait", "clone", "finalize");

    public static void main(String[] args) throws Exception {
        List<String> files = new ArrayList<>();
        boolean reachableOnly = false;
        for (String a : args) {
            if (a.equals("--reachable-only")) reachableOnly = true;
            else files.add(a);
        }
        if (files.size() < 2) {
            System.err.println("usage: PatchedReferenceCheck [--reachable-only] <stock.apk> <patched.apk> [report.txt]");
            System.exit(2);
        }
        Map<String, ClassDef> stock = load(files.get(0));
        Map<String, ClassDef> patched = load(files.get(1));
        Set<String> reachable = reachableOnly ? new Reach(stock, patched).run() : null;
        Set<String> problems = new TreeSet<>();
        int changedMethods = 0;
        int checked = 0;
        int unreached = 0;
        guardedCount = 0;
        for (ClassDef c : patched.values()) {
            ClassDef before = stock.get(c.getType());
            Map<String, Method> beforeMethods = new HashMap<>();
            if (before != null) for (Method m : before.getMethods()) beforeMethods.put(key(m), m);
            for (Method m : c.getMethods()) {
                MethodImplementation impl = m.getImplementation();
                if (impl == null) continue;
                if (reachable != null && before == null && !reachable.contains(c.getType() + "->" + key(m))) {
                    unreached++;
                    continue;
                }
                Set<String> had = new HashSet<>();
                Method old = beforeMethods.get(key(m));
                if (old != null && old.getImplementation() != null) {
                    for (Instruction i : old.getImplementation().getInstructions()) {
                        Reference r = ref(i);
                        if (r != null) had.add(r.toString());
                    }
                }
                boolean changed = false;
                int address = 0;
                for (Instruction i : impl.getInstructions()) {
                    int at = address;
                    address += i.getCodeUnits();
                    Reference r = ref(i);
                    if (r == null || had.contains(r.toString())) continue;
                    changed = true;
                    checked++;
                    String problem = r instanceof MethodReference
                            ? unresolvedMethod(patched, (MethodReference) r)
                            : r instanceof FieldReference
                            ? unresolvedField(patched, (FieldReference) r)
                            : unresolvedType(patched, (TypeReference) r);
                    if (problem != null && reachable != null && before == null && problem.startsWith("MISSING CLASS")
                            && guarded(patched, c, impl, at, ownerOf(r), r instanceof TypeReference)) {
                        guardedCount++;
                        continue;
                    }
                    if (problem != null) problems.add(problem + "    in " + c.getType() + "->" + key(m));
                }
                if (changed) changedMethods++;
            }
        }
        String summary = "methods with new references: " + changedMethods + ", new references checked: " + checked
                + ", unresolved: " + problems.size()
                + (reachable == null ? "" : ", extension methods this build's hooks can't reach, left out: " + unreached
                        + ", missing classes behind a presence check or a LinkageError catch: " + guardedCount);
        if (files.size() > 2) {
            try (PrintStream out = new PrintStream(files.get(2), "UTF-8")) {
                out.println("# " + summary);
                for (String p : problems) out.println(p);
            }
        }
        System.out.println(summary);
        for (String p : problems) System.out.println(p);
        System.exit(problems.isEmpty() ? 0 : 1);
    }

    private static int guardedCount;
    private static final Set<String> CAUGHT = Set.of("Ljava/lang/Throwable;", "Ljava/lang/Error;",
            "Ljava/lang/LinkageError;", "Ljava/lang/NoClassDefFoundError;");
    private static final Map<String, Set<String>> STRINGS = new HashMap<>();

    private static String ownerOf(Reference r) {
        if (r instanceof TypeReference) return elementType(((TypeReference) r).getType());
        return r instanceof MethodReference ? ((MethodReference) r).getDefiningClass()
                : ((FieldReference) r).getDefiningClass();
    }

    /**
     * With --reachable-only, a reference to a class this build lacks is guarded when it sits inside a try whose
     * handler catches LinkageError or wider (NoClassDefFoundError lands there). Past that, a call or field use is
     * guarded when its class, or the class it is nested in, names the missing class as a string, the way a
     * Class.forName presence check does before the code that uses it (such a filter checks in getEnabled and uses
     * the class in getFiltered). An instanceof, cast, new or class literal needs its guard in the same method,
     * before it: a read of a presence flag (a static boolean of a class that names the missing class), a call to a
     * same-class helper that reads one, or a call to a same-class no-argument boolean the patch can flip
     * (ownSettingsActivity). The class-wide rule let a bare instanceof through on TikTok Lite (#862).
     */
    private static boolean guarded(Map<String, ClassDef> classes, ClassDef c, MethodImplementation impl, int at,
                                   String missing, boolean typeUse) {
        for (com.android.tools.smali.dexlib2.iface.TryBlock<?> t : impl.getTryBlocks()) {
            if (at < t.getStartCodeAddress() || at >= t.getStartCodeAddress() + t.getCodeUnitCount()) continue;
            for (com.android.tools.smali.dexlib2.iface.ExceptionHandler h : t.getExceptionHandlers()) {
                if (h.getExceptionType() == null || CAUGHT.contains(h.getExceptionType())) return true;
            }
        }
        String dotted = missing.substring(1, missing.length() - 1).replace('/', '.');
        if (!typeUse) {
            String type = c.getType();
            int nest = type.indexOf('$');
            String outer = nest < 0 ? type : type.substring(0, nest) + ";";
            return strings(classes, type).contains(dotted) || strings(classes, outer).contains(dotted);
        }
        int address = 0;
        for (Instruction i : impl.getInstructions()) {
            if (address >= at) break;
            address += i.getCodeUnits();
            if (readsPresenceFlag(classes, i, dotted)) return true;
            if (i.getOpcode() == Opcode.INVOKE_STATIC && i instanceof ReferenceInstruction
                    && ((ReferenceInstruction) i).getReference() instanceof MethodReference) {
                MethodReference called = (MethodReference) ((ReferenceInstruction) i).getReference();
                if (!called.getDefiningClass().equals(c.getType())) continue;
                if (called.getParameterTypes().isEmpty() && called.getReturnType().equals("Z")) return true;
                Method helper = method(classes.get(c.getType()), called);
                if (helper == null || helper.getImplementation() == null) continue;
                for (Instruction h : helper.getImplementation().getInstructions()) {
                    if (readsPresenceFlag(classes, h, dotted)) return true;
                }
            }
        }
        return false;
    }

    private static boolean readsPresenceFlag(Map<String, ClassDef> classes, Instruction i, String dotted) {
        if (i.getOpcode() != Opcode.SGET_BOOLEAN || !(i instanceof ReferenceInstruction)) return false;
        String owner = ((FieldReference) ((ReferenceInstruction) i).getReference()).getDefiningClass();
        int nest = owner.indexOf('$');
        String outer = nest < 0 ? owner : owner.substring(0, nest) + ";";
        return strings(classes, owner).contains(dotted) || strings(classes, outer).contains(dotted);
    }

    private static Method method(ClassDef c, MethodReference r) {
        if (c == null) return null;
        for (Method m : c.getMethods()) {
            if (!m.getName().equals(r.getName()) || !m.getReturnType().equals(r.getReturnType())) continue;
            if (String.join("", m.getParameterTypes()).equals(String.join("", r.getParameterTypes()))) return m;
        }
        return null;
    }

    private static String elementType(String type) {
        int dims = 0;
        while (dims < type.length() && type.charAt(dims) == '[') dims++;
        return type.substring(dims);
    }

    /** A class named by instance-of, check-cast, new-instance, const-class or an array type, missing from the APK. */
    private static String unresolvedType(Map<String, ClassDef> classes, TypeReference r) {
        String type = elementType(r.getType());
        if (!type.startsWith("L") || framework(type)) return null;
        return classes.containsKey(type) ? null : "MISSING CLASS " + type;
    }

    private static Set<String> strings(Map<String, ClassDef> classes, String type) {
        return STRINGS.computeIfAbsent(type, t -> {
            Set<String> found = new HashSet<>();
            ClassDef c = classes.get(t);
            if (c == null) return found;
            for (Method m : c.getMethods()) {
                if (m.getImplementation() == null) continue;
                for (Instruction i : m.getImplementation().getInstructions()) {
                    if (!(i instanceof ReferenceInstruction)) continue;
                    Reference r = ((ReferenceInstruction) i).getReference();
                    if (r instanceof com.android.tools.smali.dexlib2.iface.reference.StringReference) {
                        found.add(((com.android.tools.smali.dexlib2.iface.reference.StringReference) r).getString());
                    }
                }
            }
            return found;
        });
    }

    /** The extension methods the hooks can reach, as "Ltype;->name(params)return". */
    private static final class Reach {
        private static final Set<String> ENTRY_POINTS = Set.of("Landroid/app/Activity;", "Landroid/app/Service;",
                "Landroid/content/BroadcastReceiver;", "Landroid/content/ContentProvider;", "Landroid/app/Application;");
        private final Map<String, ClassDef> stock;
        private final Map<String, ClassDef> patched;
        private final Map<String, ClassDef> added = new HashMap<>();
        private final Set<String> reached = new HashSet<>();
        private final Set<String> touched = new HashSet<>();
        private final Set<String> built = new HashSet<>();
        private final ArrayDeque<Method> queue = new ArrayDeque<>();

        Reach(Map<String, ClassDef> stock, Map<String, ClassDef> patched) {
            this.stock = stock;
            this.patched = patched;
            for (ClassDef c : patched.values()) if (!stock.containsKey(c.getType())) added.put(c.getType(), c);
        }

        Set<String> run() {
            for (ClassDef c : patched.values()) {
                if (stock.containsKey(c.getType())) {
                    // Stock code never names an extension class, so only the hooks lead anywhere from here.
                    for (Method m : c.getMethods()) scan(m);
                } else if (entryPoint(c)) {
                    build(c.getType());
                }
            }
            while (!queue.isEmpty()) scan(queue.removeFirst());
            return reached;
        }

        private void scan(Method m) {
            MethodImplementation impl = m.getImplementation();
            if (impl == null) return;
            for (Instruction i : impl.getInstructions()) {
                if (!(i instanceof ReferenceInstruction)) continue;
                Reference r = ((ReferenceInstruction) i).getReference();
                if (r instanceof MethodReference) call((MethodReference) r);
                else if (r instanceof FieldReference) touch(((FieldReference) r).getDefiningClass());
                else if (r instanceof TypeReference) {
                    String type = ((TypeReference) r).getType().replaceFirst("^\\[+", "");
                    if (i.getOpcode() == Opcode.NEW_INSTANCE) build(type);
                    else touch(type);
                }
            }
        }

        private void call(MethodReference r) {
            String owner = r.getDefiningClass().replaceFirst("^\\[+", "");
            if (!added.containsKey(owner)) return;
            touch(owner);
            StringBuilder sig = new StringBuilder(r.getName()).append('(');
            for (CharSequence p : r.getParameterTypes()) sig.append(p);
            String want = sig.append(')').append(r.getReturnType()).toString();
            // The declaration the call resolves to, in the owner or above it. An override below the
            // owner can only run on an instance, and build() reaches every instance method of a
            // class once something creates one.
            for (String t = owner; t != null && added.containsKey(t); t = added.get(t).getSuperclass()) {
                if (enqueue(added.get(t), want)) break;
            }
        }

        private boolean enqueue(ClassDef c, String want) {
            for (Method m : c.getMethods()) {
                if (!key(m).equals(want)) continue;
                if (reached.add(c.getType() + "->" + want) && m.getImplementation() != null) queue.add(m);
                return true;
            }
            return false;
        }

        /** A use of the class: its static initializer runs, and its parents' before it. */
        private void touch(String type) {
            ClassDef c = added.get(type);
            if (c == null || !touched.add(type)) return;
            enqueue(c, "<clinit>()V");
            if (c.getSuperclass() != null) touch(c.getSuperclass());
            for (String i : c.getInterfaces()) touch(i);
        }

        /** A new instance: any of its instance methods may be called back, by the framework too. */
        private void build(String type) {
            ClassDef c = added.get(type);
            if (c == null || !built.add(type)) return;
            touch(type);
            for (Method m : c.getMethods()) {
                if ((m.getAccessFlags() & 0x8) == 0) enqueue(c, key(m));
            }
            if (c.getSuperclass() != null) build(c.getSuperclass());
        }

        private boolean entryPoint(ClassDef c) {
            Set<String> seen = new HashSet<>();
            for (String t = c.getSuperclass(); t != null && seen.add(t); ) {
                if (ENTRY_POINTS.contains(t)) return true;
                ClassDef d = patched.get(t);
                if (d == null) {
                    // Another framework parent (PreferenceActivity, JobService): judged by its name.
                    return framework(t) && t.matches(".*(Activity|Service|Receiver|Provider|Application);");
                }
                t = d.getSuperclass();
            }
            return false;
        }
    }

    private static Map<String, ClassDef> load(String apk) throws Exception {
        Map<String, ClassDef> byType = new HashMap<>();
        MultiDexContainer<? extends DexFile> container = DexFileFactory.loadDexContainer(new File(apk), Opcodes.forApi(34));
        // ART loads classes.dex, then classes2.dex and on: the first definition of a type wins.
        for (String entry : container.getDexEntryNames()) {
            for (ClassDef c : container.getEntry(entry).getDexFile().getClasses()) byType.putIfAbsent(c.getType(), c);
        }
        return byType;
    }

    private static String key(Method m) {
        StringBuilder b = new StringBuilder(m.getName()).append('(');
        for (CharSequence p : m.getParameterTypes()) b.append(p);
        return b.append(')').append(m.getReturnType()).toString();
    }

    private static Reference ref(Instruction i) {
        if (!(i instanceof ReferenceInstruction)) return null;
        Reference r = ((ReferenceInstruction) i).getReference();
        return r instanceof MethodReference || r instanceof FieldReference || r instanceof TypeReference ? r : null;
    }

    private static boolean framework(String type) {
        for (String p : FRAMEWORK) if (type.startsWith(p)) return true;
        return false;
    }

    private static String unresolvedMethod(Map<String, ClassDef> classes, MethodReference r) {
        String owner = r.getDefiningClass();
        // The boot classpath answers framework classes, even ones the APK carries a copy of.
        if (owner.startsWith("[") || framework(owner)) return null;
        if (!classes.containsKey(owner)) return "MISSING CLASS " + r;
        StringBuilder sig = new StringBuilder(r.getName()).append('(');
        for (CharSequence p : r.getParameterTypes()) sig.append(p);
        String want = sig.append(')').append(r.getReturnType()).toString();
        ArrayDeque<String> queue = new ArrayDeque<>(List.of(owner));
        Set<String> seen = new HashSet<>();
        boolean frameworkAbove = false;
        while (!queue.isEmpty()) {
            String t = queue.removeFirst();
            if (!seen.add(t)) continue;
            ClassDef c = classes.get(t);
            if (c == null || framework(t)) {
                if (!t.equals("Ljava/lang/Object;")) frameworkAbove = true;
                continue;
            }
            for (Method m : c.getMethods()) if (key(m).equals(want)) return null;
            if (c.getSuperclass() != null) queue.add(c.getSuperclass());
            queue.addAll(c.getInterfaces());
        }
        if (frameworkAbove || OBJECT_METHODS.contains(r.getName())) return null;
        return "MISSING METHOD " + r;
    }

    private static String unresolvedField(Map<String, ClassDef> classes, FieldReference r) {
        String owner = r.getDefiningClass();
        if (framework(owner)) return null;
        if (!classes.containsKey(owner)) return "MISSING CLASS " + r;
        ArrayDeque<String> queue = new ArrayDeque<>(List.of(owner));
        Set<String> seen = new HashSet<>();
        boolean frameworkAbove = false;
        while (!queue.isEmpty()) {
            String t = queue.removeFirst();
            if (!seen.add(t)) continue;
            ClassDef c = classes.get(t);
            if (c == null || framework(t)) {
                if (!t.equals("Ljava/lang/Object;")) frameworkAbove = true;
                continue;
            }
            for (Field f : c.getFields()) if (f.getName().equals(r.getName()) && f.getType().equals(r.getType())) return null;
            if (c.getSuperclass() != null) queue.add(c.getSuperclass());
            queue.addAll(c.getInterfaces());
        }
        return frameworkAbove ? null : "MISSING FIELD " + r;
    }
}
