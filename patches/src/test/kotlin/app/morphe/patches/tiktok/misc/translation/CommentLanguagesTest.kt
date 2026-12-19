package app.morphe.patches.tiktok.misc.translation

import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentLanguagesTest {
    @Test fun `only the observer that subscribes to the comment response takes its first value`() {
        fun reader(call: String) = MutableMethod(
            ImmutableMethod("Lapp/Stream;", "read", emptyList(), "Ljava/lang/Object;", AccessFlags.PUBLIC.value,
                null, null, ImmutableMethodImplementation(2, emptyList(), null, null)),
        ).apply {
            addInstructions(0, """
                new-instance v0, Lapp/Observer;
                invoke-direct {v0}, Lapp/Observer;-><init>()V
                $call
                new-instance v0, Ljava/util/NoSuchElementException;
                invoke-direct {v0}, Ljava/util/NoSuchElementException;-><init>()V
                throw v0
            """)
        }
        assertTrue(reader("invoke-virtual {v1, v0}, Lapp/Stream;->subscribe(Lapp/Observer;)V").takesFirstResponse())
        assertFalse(reader("invoke-virtual {v0}, Lapp/Observer;->single()Ljava/lang/Object;").takesFirstResponse())
    }
}
