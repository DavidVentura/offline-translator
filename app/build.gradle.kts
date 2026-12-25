plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.android)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.ktlint)
  alias(libs.plugins.detekt)
}

val abiCodes = mapOf("armeabi-v7a" to 1, "arm64-v8a" to 2, "x86" to 3, "x86_64" to 4)
val defaultDevAbis = listOf("arm64-v8a", "x86_64")

android {
  namespace = "dev.davidv.translator"
  compileSdk = 37
  ndkVersion = "28.0.13004108"
  buildToolsVersion = "37.0.0"

  sourceSets {
    getByName("main") {
      java.srcDir(layout.buildDirectory.dir("generated/source/uniffi/kotlin").get().asFile)
    }
  }
  defaultConfig {
    applicationId = "dev.davidv.translator"
    minSdk = 23
    targetSdk = 36
    versionCode = 34
    versionName = "0.9.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  flavorDimensions += "accessibility"
  productFlavors {
    create("full") {
      dimension = "accessibility"
      buildConfigField("boolean", "HAS_ACCESSIBILITY_SERVICE", "true")
    }
    // Play Protect refuses sideloaded installs of apps declaring an accessibility service, with no
    // way to override, so GitHub also ships this build without it.
    create("noAccessibility") {
      dimension = "accessibility"
      buildConfigField("boolean", "HAS_ACCESSIBILITY_SERVICE", "false")
    }
  }

  splits {
    abi {
      isEnable = true
      reset()
      val targetAbi = project.findProperty("targetAbi")?.toString()
      if (targetAbi != null) {
        include(targetAbi)
      } else {
        include(*defaultDevAbis.toTypedArray())
      }
      isUniversalApk = false
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      // The embedded VCS revision would make the APK depend on checkout state (a dirty tree or a
      // build from a tarball yields a different file), which breaks reproducing F-Droid's build.
      vcsInfo {
        include = false
      }
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro",
      )
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    aidl = true
    compose = true
    buildConfig = true
  }

  androidResources {
    generateLocaleConfig = true
  }

  lint {
    // Translations are managed in Weblate and land incrementally, so partial
    // locales are expected; completeness is tracked there, not by the build.
    disable += "MissingTranslation"
    // minSdk is 23 and nothing at runtime catches an API 24+ call there until a user on old
    // Android hits it, so release builds refuse to ship one.
    fatal += "NewApi"
    // The pre-push hook gates on exactly what release builds refuse, without the other checks'
    // run time or their advisory errors.
    if (providers.gradleProperty("lintNewApiOnly").isPresent) {
      checkOnly += "NewApi"
    }
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    // Resource-type annotations like @StringRes on constructor properties must reach the field and
    // getter too, so lint checks reads of the property and not only the constructor argument.
    freeCompilerArgs.add("-Xannotation-default-target=param-property")
  }
}

androidComponents {
  onVariants { variant ->
    variant.outputs.forEach { output ->
      val abi =
        output.filters.find { it.filterType == com.android.build.api.variant.FilterConfiguration.FilterType.ABI }?.identifier
          ?: return@forEach
      output.versionCode.set(android.defaultConfig.versionCode!! * 10 + abiCodes.getValue(abi))
    }
  }
}

val bindingsRootDir = file("src/main/bindings")
val bindingsBindgenRootDir = file("bindings-bindgen")
val jniLibsRootDir = file("src/main/jniLibs")
val ndk = android.ndkDirectory.absolutePath
val bindingsAndroidApi = 23

fun jniLibAbiDir(abi: String) = File(jniLibsRootDir, abi)

fun cargoEncodedRustflags(abi: String): String {
  val rtArch =
    when (abi) {
      "arm64-v8a" -> "aarch64-android"
      "armeabi-v7a" -> "arm-android"
      "x86" -> "i686-android"
      "x86_64" -> "x86_64-android"
      else -> error("Unknown abi $abi")
    }
  val rtLib = "$ndk/toolchains/llvm/prebuilt/linux-x86_64/lib/clang/19/lib/linux/libclang_rt.builtins-$rtArch.a"
  // rustc's armv7 Android target predates the NDK making NEON mandatory, so the C++ half of the
  // library already needs it and only Rust has to be told.
  val targetFeatures = if (abi == "armeabi-v7a") listOf("-C", "target-feature=+neon") else emptyList()
  return listOf(
    "--remap-path-prefix=${rootProject.projectDir.absolutePath}=.",
    "--remap-path-prefix=/home/vagrant/.cargo=/",
    "--remap-path-prefix=/usr/local/cargo=/",
    "-C",
    "link-arg=-Wl,--threads=1",
    "-C",
    "link-arg=-Wl,--sort-section=name",
    "-C",
    "link-arg=-Wl,--sort-common",
    "-C",
    "link-arg=$rtLib",
  ).plus(targetFeatures).joinToString("\u001f")
}

val abiToTaskSuffix =
  mapOf(
    "arm64-v8a" to "Aarch64",
    "armeabi-v7a" to "ArmeabiV7a",
    "x86_64" to "X86_64",
    "x86" to "X86",
  )

fun registerCargoNdkTask(
  name: String,
  description: String,
  crateDir: File,
  abi: String,
  outputLibs: List<String>,
) = tasks.register<Exec>(name) {
  group = "build"
  this.description = description
  inputs.file(crateDir.resolve("Cargo.toml"))
  inputs.file(crateDir.resolve("Cargo.lock"))
  inputs.file(crateDir.resolve(".cargo/config.toml"))
  inputs.dir(crateDir.resolve("src"))

  // Local-dev convenience: auto-discover any `path = "..."`
  // dependency in Cargo.toml and watch its `src/` so editing the
  // path-deped crate (typically translator-rs in a sibling
  // checkout) invalidates this task without a manual cache-bust.
  // CI uses git deps — the parsed paths don't exist there, so the
  // inputs.dir calls are skipped and behaviour is unchanged.
  val cargoTomlText = crateDir.resolve("Cargo.toml").readText()
  // Matches both `path = "..."` (own-line dep) and the inline
  // `name = { path = "..." }` form used by [patch] overrides; the
  // leading anchor still skips commented-out lines.
  val pathDepRegex = Regex("""(?m)^\s*(?:[A-Za-z0-9_-]+\s*=\s*\{\s*)?path\s*=\s*"([^"]+)"""")
  pathDepRegex.findAll(cargoTomlText).forEach { match ->
    val raw = match.groupValues[1]
    val resolved =
      if (File(raw).isAbsolute) File(raw) else crateDir.resolve(raw).normalize()
    val srcDir = resolved.resolve("src")
    if (srcDir.exists()) {
      inputs.dir(srcDir)
      val depCargo = resolved.resolve("Cargo.toml")
      if (depCargo.exists()) inputs.file(depCargo)
    }
    resolved.resolve("crates").listFiles()?.forEach { crate ->
      val crateSrc = crate.resolve("src")
      if (crateSrc.exists()) {
        inputs.dir(crateSrc)
        val crateCargo = crate.resolve("Cargo.toml")
        if (crateCargo.exists()) inputs.file(crateCargo)
      }
    }
  }
  val rustflags = cargoEncodedRustflags(abi)
  inputs.property("abi", abi)
  inputs.property("androidApi", bindingsAndroidApi)
  inputs.property("androidNdkRoot", ndk)
  inputs.property("cargoEncodedRustflags", rustflags)
  inputs.property("cargoProfile", "release")
  outputLibs.forEach { outputs.file(File(jniLibAbiDir(abi), it)) }

  workingDir = crateDir
  environment("ANDROID_NDK_ROOT", ndk)
  environment("ANDROID_NDK_HOME", ndk)
  environment("CARGO_ENCODED_RUSTFLAGS", rustflags)
  // CMake cross-compile contract for slimt-sys: parent build owns
  // toolchain selection, the -sys crate just forwards these.
  environment(
    "CMAKE_TOOLCHAIN_FILE",
    File(ndk, "build/cmake/android.toolchain.cmake").absolutePath,
  )
  environment("ANDROID_ABI", abi)
  environment("ANDROID_PLATFORM", "android-$bindingsAndroidApi")
  environment("CMAKE_GENERATOR", "Ninja")
  commandLine(
    "cargo",
    "ndk",
    "build",
    "--lib",
    "--target",
    abi,
    "--release",
    "--platform",
    bindingsAndroidApi.toString(),
    "--link-libcxx-shared",
    "--output-dir",
    "../jniLibs",
  )
}

val abiToBindingsTask =
  abiToTaskSuffix.mapValues { (abi, taskSuffix) ->
    registerCargoNdkTask(
      "buildBindings$taskSuffix",
      "Build Rust bindings library for $abi",
      bindingsRootDir,
      abi,
      listOf("libbindings.so", "libc++_shared.so"),
    )
  }

// Separate cdylib for the on-device ONNX->MNN migration converter. It links the
// MNN converter (full protobuf), which cannot share a binary with slimt's
// sentencepiece (protobuf-lite), so it must NOT be part of libbindings.so.
val converterRootDir = file("src/main/model-converter")

val abiToConverterTask =
  abiToTaskSuffix.mapValues { (abi, taskSuffix) ->
    registerCargoNdkTask(
      "buildModelConverter$taskSuffix",
      "Build the ONNX->MNN converter library for $abi",
      converterRootDir,
      abi,
      // libc++_shared.so is produced/owned by the bindings task; this task only
      // owns its own .so to avoid overlapping gradle outputs.
      listOf("libmodel_converter.so"),
    )
  }

val targetAbi = project.findProperty("targetAbi")?.toString()
val selectedAbis =
  if (targetAbi != null) {
    listOf(targetAbi)
  } else {
    defaultDevAbis
  }
val bindingsTasks = selectedAbis.mapNotNull { abiToBindingsTask[it] }
val converterTasks = selectedAbis.mapNotNull { abiToConverterTask[it] }

val bindgenHostBinary = File(bindingsBindgenRootDir, "target/release/uniffi-bindgen")

val buildUniffiBindgen =
  tasks.register("buildUniffiBindgen", Exec::class) {
    group = "build"
    description = "Build the host uniffi-bindgen binary"
    workingDir = bindingsBindgenRootDir
    inputs.file(bindingsBindgenRootDir.resolve("Cargo.toml"))
    inputs.dir(bindingsBindgenRootDir.resolve("src"))
    outputs.file(bindgenHostBinary)
    commandLine("cargo", "build", "--release")
  }

val generatedBindingsDir = layout.buildDirectory.dir("generated/source/uniffi/kotlin")

val bindgenSourceAbi = selectedAbis.first()
val bindgenSourceLib = File(jniLibAbiDir(bindgenSourceAbi), "libbindings.so")

val generateUniffiBindings =
  tasks.register("generateUniffiBindings", Exec::class) {
    group = "build"
    description = "Generate Kotlin bindings from the compiled libbindings.so"
    dependsOn(buildUniffiBindgen)
    dependsOn(abiToBindingsTask.getValue(bindgenSourceAbi))
    workingDir = bindingsRootDir
    inputs.file(bindgenHostBinary)
    inputs.file(bindgenSourceLib)
    inputs.file(bindingsRootDir.resolve("uniffi.toml"))
    outputs.dir(generatedBindingsDir)
    doFirst {
      val outDir = generatedBindingsDir.get().asFile
      outDir.deleteRecursively()
      outDir.mkdirs()
    }
    commandLine(
      bindgenHostBinary.absolutePath,
      "generate",
      bindgenSourceLib.absolutePath,
      "--language",
      "kotlin",
      "--out-dir",
      generatedBindingsDir.get().asFile.absolutePath,
      "--no-format",
      "--metadata-no-deps",
      // Without the dependencies' metadata only our own crate would pick this up.
      "--config",
      bindingsRootDir.resolve("uniffi.toml").absolutePath,
    )
  }

tasks.named("preBuild") {
  dependsOn(bindingsTasks)
  dependsOn(converterTasks)
  dependsOn(generateUniffiBindings)
}

dependencies {

  compileOnly(project(":system-stubs"))
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.lifecycle.process)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.ui.tooling.preview)
  implementation(libs.androidx.material3)
  implementation(libs.androidx.material.icons.core)
  implementation(libs.material)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.exifinterface)
  testImplementation(libs.junit)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.uiautomator)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.ui.test.junit4)
  debugImplementation(libs.androidx.ui.tooling)
  debugImplementation(libs.androidx.ui.test.manifest)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.kotlinx.serialization.json)
  implementation("com.github.yalantis:ucrop:2.2.11")
  implementation("net.java.dev.jna:jna:5.19.1@aar")
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  detektPlugins(project(":detekt-rules"))
}

ktlint {
  version.set("1.0.1")
  android.set(true)
  reporters {
    reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.PLAIN)
    reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.CHECKSTYLE)
  }
  filter {
    exclude { it.file.path.contains("generated/") }
  }
}

detekt {
  config.setFrom(file("$projectDir/detekt-config.yml"))
  buildUponDefaultConfig = true
}

tasks.register<io.gitlab.arturbosch.detekt.Detekt>("detektHardcodedStrings") {
  description = "Fails the build on any hardcoded user-facing string (NoHardcodedUiString)."
  group = "verification"
  buildUponDefaultConfig = false
  config.setFrom(file("$projectDir/detekt-hardcoded-strings.yml"))
  setSource(files("src/main/java"))
  include("**/*.kt")
  reports {
    html.required.set(false)
    xml.required.set(false)
    txt.required.set(false)
    sarif.required.set(false)
    md.required.set(false)
  }
}
