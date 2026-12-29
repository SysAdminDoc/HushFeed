import com.android.tools.smali.dexlib2.DexFileFactory;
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

import java.io.File;
import java.io.PrintStream;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * PatchedReferenceCheck <stock.apk> <patched.apk> [report.txt]
 *
 * Every method and field reference a patched build's code has that the same stock method didn't (the hooks the
 * patches emit and the extension's own classes) has to resolve against the patched APK's classes: the owner, or a
 * class or interface above it, declares that member with that signature. A hook that names a member the target
 * build renamed (48.3.3's UiStateViewAssem.b8() left in the 48.4.2 chat composer hook) compiles, applies, passes
 * every fingerprint and only fails when ART runs it, with NoSuchMethodError. A chain that reaches a framework class
 * is left to the boot classpath, as is any framework-owned reference. Exits 1 and prints one line per unresolved
 * reference, with the method that holds it.
 */
public class PatchedReferenceCheck {
    private static final String[] FRAMEWORK = {"Landroid/", "Ljava/", "Ljavax/", "Ldalvik/", "Lorg/json/", "Lorg/w3c/",
            "Lorg/xml/", "Lorg/apache/http/", "Lsun/", "Llibcore/", "Lcom/android/internal/", "Lorg/ccil/"};
    private static final Set<String> OBJECT_METHODS = Set.of("equals", "hashCode", "toString", "getClass", "notify",
            "notifyAll", "wait", "clone", "finalize");

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("usage: PatchedReferenceCheck <stock.apk> <patched.apk> [report.txt]");
            System.exit(2);
        }
        Map<String, ClassDef> stock = load(args[0]);
        Map<String, ClassDef> patched = load(args[1]);
        Set<String> problems = new TreeSet<>();
        int changedMethods = 0;
        int checked = 0;
        for (ClassDef c : patched.values()) {
            ClassDef before = stock.get(c.getType());
            Map<String, Method> beforeMethods = new HashMap<>();
            if (before != null) for (Method m : before.getMethods()) beforeMethods.put(key(m), m);
            for (Method m : c.getMethods()) {
                MethodImplementation impl = m.getImplementation();
                if (impl == null) continue;
                Set<String> had = new HashSet<>();
                Method old = beforeMethods.get(key(m));
                if (old != null && old.getImplementation() != null) {
                    for (Instruction i : old.getImplementation().getInstructions()) {
                        Reference r = ref(i);
                        if (r != null) had.add(r.toString());
                    }
                }
                boolean changed = false;
                for (Instruction i : impl.getInstructions()) {
                    Reference r = ref(i);
                    if (r == null || had.contains(r.toString())) continue;
                    changed = true;
                    checked++;
                    String problem = r instanceof MethodReference
                            ? unresolvedMethod(patched, (MethodReference) r)
                            : unresolvedField(patched, (FieldReference) r);
                    if (problem != null) problems.add(problem + "    in " + c.getType() + "->" + key(m));
                }
                if (changed) changedMethods++;
            }
        }
        String summary = "methods with new references: " + changedMethods + ", new references checked: " + checked
                + ", unresolved: " + problems.size();
        if (args.length > 2) {
            try (PrintStream out = new PrintStream(args[2], "UTF-8")) {
                out.println("# " + summary);
                for (String p : problems) out.println(p);
            }
        }
        System.out.println(summary);
        for (String p : problems) System.out.println(p);
        System.exit(problems.isEmpty() ? 0 : 1);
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
        return r instanceof MethodReference || r instanceof FieldReference ? r : null;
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
