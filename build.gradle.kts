plugins {
    alias(libs.plugins.android.library) apply false
}

// One Bouncy Castle version across every module, because the request arrives in more places
// than any single module can see. The patcher pins 1.77 and the Android build tools (AGP 9.5.3)
// ask for 1.80.2. 1.77 is inside CVE-2025-8916 (1.44 to 1.78) and CVE-2026-5588 (1.67 to 1.83,
// apart from the 1.80.2 and 1.81.1 maintenance releases), and both are inside CVE-2026-97873
// (everything before 1.86); the reviewed release is the one gradle/libs.versions.toml pins, which says why
// it is that one. None of this reaches the payload injected into TikTok. It is the build and signing
// classpath, and the repository's rule is that a known-affected component does not stay in a
// reproducible graph.
//
// Per module this was applied twice and still missed three graphs: :extensions:shared's release
// runtime classpath, which has no force of its own, and two configurations the Android plugin
// makes for itself. The settings classpath is forced separately in settings.gradle.kts, which
// resolves before this file exists.
val reviewedBouncyCastle = libs.versions.bouncycastle.get()
// Guava the same way, for the same reason: the patcher's own graph and the Robolectric test graph
// each ask for a release inside CVE-2026-102554 and CVE-2026-118042, and the catalog's pin
// reaches only :patches. The catalog says which release
// and why.
val reviewedGuava = libs.versions.guava.get()

/**
 * The same two pins, applied to what every published component asks for. A force on the
 * configurations container misses graphs the Android plugin resolves from a detached
 * configuration, which is how lint loads its own classpath: lint-gradle still brought Guava
 * 33.3.1 and Bouncy Castle 1.79 with only the force in place. A dependency rewritten here is
 * required at the reviewed release, so it wins over an older request wherever the graph comes from.
 */
abstract class ReviewedReleasesRule @javax.inject.Inject constructor(
    private val bouncyCastle: String,
    private val guava: String,
) : ComponentMetadataRule {
    override fun execute(context: ComponentMetadataContext) {
        context.details.allVariants {
            withDependencies {
                forEach { dependency ->
                    val reviewed = when {
                        dependency.group == "org.bouncycastle" -> bouncyCastle
                        dependency.group == "com.google.guava" && dependency.name == "guava" -> guava
                        else -> null
                    }
                    if (reviewed != null) {
                        // The Bouncy Castle gates in :patches and :extensions:tiktok fail on a
                        // request nobody has reviewed, but their eachDependency only ever sees
                        // this rewrite's answer. The original goes along as the reason so the
                        // gates can read it off the resolved component. Strict and preferred too:
                        // a request that only prefers a version leaves required blank.
                        if (dependency.group == "org.bouncycastle") {
                            val asked = dependency.versionConstraint.run {
                                listOf(strictVersion, requiredVersion, preferredVersion).firstOrNull { !it.isNullOrBlank() }
                            }
                            dependency.because(BOUNCY_CASTLE_REQUEST + asked.orEmpty())
                        }
                        dependency.version { require(reviewed) }
                    }
                }
            }
        }
    }

    companion object {
        /** Starts the reason a rewritten Bouncy Castle request carries; the original version follows. */
        const val BOUNCY_CASTLE_REQUEST = "Bouncy Castle request before the reviewed rewrite: "
    }
}

allprojects {
    extra["bouncyCastleRequestReason"] = ReviewedReleasesRule.BOUNCY_CASTLE_REQUEST
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.bouncycastle") {
                useVersion(reviewedBouncyCastle)
                because("The build classpath must use the reviewed Bouncy Castle release.")
            }
            if (requested.group == "com.google.guava" && requested.name == "guava") {
                useVersion(reviewedGuava)
                because("The build classpath must use the Guava release outside CVE-2026-102554 and CVE-2026-118042.")
            }
        }
    }
    dependencies.components.all(ReviewedReleasesRule::class.java) {
        params(reviewedBouncyCastle, reviewedGuava)
    }
}
