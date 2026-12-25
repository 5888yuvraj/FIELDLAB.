import java.io.File
import java.security.MessageDigest
import org.gradle.api.GradleException
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

buildscript {
  repositories {
    mavenCentral()
    google()
  }
  dependencies {
    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
  }
  configurations.classpath {
    resolutionStrategy.force("com.google.errorprone:error_prone_annotations:2.28.0")
  }
}

apply(plugin = "org.jetbrains.kotlin.jvm")

repositories {
  mavenCentral()
  google()
}

val repoRoot: File = projectDir.parentFile.parentFile.canonicalFile
val productionRoot: File = file(
  providers.gradleProperty("productionSourceRoot").orNull
    ?: File(repoRoot, "app/src/main/java").absolutePath
).canonicalFile

val productionSourcePaths = listOf(
  "com/example/physics/PhysicsModels.kt",
  "com/example/physics/acoustics/AcousticModels.kt",
  "com/example/physics/acoustics/AcousticInterfaceAnalysis.kt",
  "com/example/physics/acoustics/AcousticRelaxationModels.kt",
  "com/example/physics/acoustics/DispersiveLayeredAcousticModels.kt",
  "com/example/physics/acoustics/LayeredAcousticModels.kt",
  "com/example/physics/acoustics/RelaxationAcousticWaveModels.kt",
  "com/example/physics/acoustics/LayeredRelaxationWaveModels.kt",
  "com/example/physics/acoustics/LayeredRelaxationWaveEngine.kt",
  "com/example/physics/acoustics/AcousticProbeModels.kt",
  "com/example/physics/acoustics/AcousticProbeRecorder.kt",
  "com/example/physics/acoustics/AcousticProbeAnalysis.kt",
  "com/example/ui/acoustics/LayeredTimeDomainModels.kt",
  "com/example/ui/acoustics/LayeredTimeDomainProbeModels.kt",
  "com/example/ui/acoustics/LayeredTimeDomainProbeCoordinator.kt",
  "com/example/ui/acoustics/LayeredTimeDomainController.kt",
)

val stubSourcePaths = listOf(
  "androidx/lifecycle/LifecycleViewModelStub.kt",
  "com/example/ui/acoustics/LayeredTimeDomainProbeMarkerStub.kt",
)

val stubRoot = file("src/stubs/kotlin").canonicalFile

val verifiedProductionFiles = productionSourcePaths.map { rel ->
  val srcFile = File(productionRoot, rel)
  if (!srcFile.isFile) {
    throw GradleException("Missing required FIELDLAB production source file: ${srcFile.absolutePath}")
  }
  val accidentalCopyInStubs = File(stubRoot, rel)
  if (accidentalCopyInStubs.exists()) {
    throw GradleException("Forbidden copy of production source detected in stubs: ${accidentalCopyInStubs.absolutePath}")
  }
  rel to srcFile
}

val verifiedStubFiles = stubSourcePaths.map { rel ->
  val stubFile = File(stubRoot, rel)
  if (!stubFile.isFile) {
    throw GradleException("Missing required harness stub file: ${stubFile.absolutePath}")
  }
  rel to stubFile
}

fun sha256Hex(file: File): String {
  val digest = MessageDigest.getInstance("SHA-256")
  file.inputStream().use { input ->
    val buffer = ByteArray(8192)
    while (true) {
      val read = input.read(buffer)
      if (read <= 0) break
      digest.update(buffer, 0, read)
    }
  }
  return digest.digest().joinToString("") { "%02x".format(it) }
}

val manifestDir = layout.buildDirectory.dir("generated/resources/manifest")

val generateProductionManifest by tasks.registering {
  inputs.files(verifiedProductionFiles.map { it.second })
  inputs.files(verifiedStubFiles.map { it.second })
  outputs.dir(manifestDir)
  doLast {
    val outDir = manifestDir.get().asFile
    outDir.mkdirs()
    val manifestFile = File(outDir, "production-sources.sha256")
    val lines = buildList {
      add("# productionRoot=${productionRoot.absolutePath}")
      verifiedProductionFiles.forEach { (rel, file) ->
        add("PROD\t${sha256Hex(file)}\tapp/src/main/java/$rel\t${file.absolutePath}")
      }
      verifiedStubFiles.forEach { (rel, file) ->
        add("STUB\t${sha256Hex(file)}\ttools/r7g1-recovery-verification/src/stubs/kotlin/$rel\t${file.absolutePath}")
      }
    }
    manifestFile.writeText(lines.joinToString("\n") + "\n")
  }
}

val javaExt = extensions.getByType(JavaPluginExtension::class.java)
javaExt.sourceCompatibility = JavaVersion.VERSION_11
javaExt.targetCompatibility = JavaVersion.VERSION_11
javaExt.sourceSets {
  named("main") {
    java.setSrcDirs(emptyList<File>())
    extensions.getByName("kotlin").let { kotlinSet ->
      val methodSetSrcDirs = kotlinSet.javaClass.getMethod("setSrcDirs", Iterable::class.java)
      val methodSetIncludes = kotlinSet.javaClass.getMethod("setIncludes", Iterable::class.java)
      methodSetSrcDirs.invoke(kotlinSet, listOf(productionRoot, stubRoot))
      methodSetIncludes.invoke(kotlinSet, productionSourcePaths + stubSourcePaths)
    }
  }
  named("test") {
    resources.srcDir(manifestDir)
  }
}

tasks.named("compileKotlin", org.jetbrains.kotlin.gradle.tasks.KotlinCompile::class.java) {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_11)
  }
}

tasks.named("compileTestKotlin", org.jetbrains.kotlin.gradle.tasks.KotlinCompile::class.java) {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_11)
  }
}

tasks.named("processTestResources") {
  dependsOn(generateProductionManifest)
}

configurations.matching { it.name.startsWith("kotlinCompilerPluginClasspath") }.configureEach {
  exclude(group = "org.jetbrains.kotlin", module = "kotlin-scripting-compiler-embeddable")
}

dependencies {
  "implementation"("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
  "testImplementation"("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
  "testImplementation"("junit:junit:4.13.2")
}

tasks.named<Test>("test") {
  dependsOn(generateProductionManifest)
  systemProperty("r7g1r1.productionRoot", productionRoot.absolutePath)
  testLogging {
    events("passed", "skipped", "failed", "standardOut", "standardError")
    showStandardStreams = true
    exceptionFormat = TestExceptionFormat.FULL
  }
}
