plugins { kotlin("jvm") }

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation("com.android.tools.smali:smali-dexlib2:3.0.9")
    implementation(project(":resolver"))
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

val sample17 = rootProject.file("work/samples/line-26.17.0/base.apk")
val sample7 = rootProject.file("work/samples/line-26.7.0/base.apk")
val reference = rootProject.file("work/reference/privatelein-10.3.5/reference.apk")
val contracts =
    mapOf(
        "ReadReceipt" to listOf(sample17, sample7),
        "Unsend" to listOf(sample17, sample7, reference),
        "ChatUi" to listOf(sample17, sample7),
        "ChatRefinement" to listOf(sample17, sample7),
        "ChatReadState" to listOf(sample17, sample7),
        "Home" to listOf(sample17, reference),
        "Resolver" to listOf(sample17, sample7),
    )
val checks =
    contracts.map { (name, samples) ->
        tasks.register<JavaExec>("verify${name}Dex") {
            dependsOn(tasks.named("classes"))
            classpath = sourceSets.main.get().runtimeClasspath
            mainClass.set("scripts.Verify${name}Dex")
            workingDir(rootProject.projectDir)
            args(samples.map { it.absolutePath })
            maxHeapSize = "2g"
        }
    }

tasks.register("verifyPinned") { dependsOn(checks) }

val labsChecks = listOf("17" to sample17, "7" to sample7).map { (version, sample) ->
    tasks.register<JavaExec>("verifyLabs${version}Dex") {
        dependsOn(tasks.named("classes"))
        classpath = sourceSets.main.get().runtimeClasspath
        mainClass.set("scripts.VerifyLineSample")
        workingDir(rootProject.projectDir)
        args(sample.absolutePath)
        maxHeapSize = "2g"
    }
}
tasks.named("verifyPinned") { dependsOn(labsChecks) }

// Recheck the 26.17 adapter contracts against the device-exported patch build.
val patch17 = rootProject.file("work/samples/line-26.17.1/base.apk")
val patchChecks = (contracts.keys + "Labs").map { name ->
    tasks.register<JavaExec>("verifyPatch17${name}Dex") {
        dependsOn(tasks.named("classes"))
        classpath = sourceSets.main.get().runtimeClasspath
        mainClass.set(if (name == "Labs") "scripts.VerifyLineSample" else "scripts.Verify${name}Dex")
        workingDir(rootProject.projectDir)
        args(when (name) {
            "Unsend" -> listOf(patch17, sample7, reference)
            "Home" -> listOf(patch17, reference)
            else -> listOf(patch17)
        }.map { it.absolutePath })
        maxHeapSize = "2g"
    }
}
tasks.register("verifyPatch17") { dependsOn(patchChecks) }

// Run the same assertions on the actual new DEX, with the shipped symbol translation.
// Separate source sets keep the original baseline suite unchanged and independently runnable.
val line18 by sourceSets.creating
configurations[line18.implementationConfigurationName].extendsFrom(configurations.implementation.get())
val prepareLine18Contracts = tasks.register<Exec>("prepareLine18Contracts") {
    inputs.files(fileTree("src/main/kotlin/scripts") { include("*.kt") })
    inputs.file(rootProject.file("app/src/test/kotlin/tw/orstudio/cleverline/HostSymbols.kt"))
    inputs.file(rootProject.file("scripts/prepare_line18_contracts.py"))
    outputs.dir(rootProject.file("work/line18-verification"))
    workingDir(rootProject.projectDir)
    commandLine(providers.gradleProperty("pythonExecutable").getOrElse("python"),
        "-X", "utf8", "scripts/prepare_line18_contracts.py")
}
kotlin.sourceSets.named("line18") { kotlin.srcDir(rootProject.file("work/line18-verification")) }
tasks.named("compileLine18Kotlin") { dependsOn(prepareLine18Contracts) }
val sample18 = rootProject.file("work/samples/line-26.18.2/base.apk")
val line18Checks = (contracts.keys + "Labs").map { name ->
    tasks.register<JavaExec>("verifyLine18${name}Dex") {
        dependsOn(tasks.named(line18.classesTaskName))
        classpath = line18.runtimeClasspath
        mainClass.set(if (name == "Labs") "scripts.VerifyLineSample" else "scripts.Verify${name}Dex")
        workingDir(rootProject.projectDir)
        args(when (name) {
            "Unsend" -> listOf(sample18, sample7, reference)
            "Home" -> listOf(sample18, reference)
            else -> listOf(sample18)
        }.map { it.absolutePath })
        maxHeapSize = "2g"
    }
}
tasks.register("verifyLine18") { dependsOn(line18Checks) }
tasks.register("verifyAllHosts") {
    dependsOn(tasks.named("verifyPinned"), tasks.named("verifyPatch17"), tasks.named("verifyLine18"))
}

tasks.register<JavaExec>("compareHostUpdate") {
    dependsOn(tasks.named("classes"))
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("scripts.CompareHostDex")
    workingDir(rootProject.projectDir)
    args(
        providers.gradleProperty("previousHostApk").getOrElse(sample17.absolutePath),
        providers.gradleProperty("newHostApk").getOrElse(sample18.absolutePath),
        providers.gradleProperty("hostSymbolTargets").getOrElse(
            rootProject.file("app/src/test/kotlin/tw/orstudio/cleverline/HostSymbols.kt").absolutePath),
    )
    maxHeapSize = "4g"
}

tasks.register<JavaExec>("inspectSemantic") {
    dependsOn(tasks.named("classes"))
    classpath=sourceSets.main.get().runtimeClasspath
    mainClass.set("scripts.InspectSemantic")
    workingDir(rootProject.projectDir)
    args(providers.gradleProperty("inspectArgs").get().split("|"))
    maxHeapSize="3g"
}

tasks.register<JavaExec>("verifyPremiumMessages") {
    dependsOn(tasks.named("classes"))
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("scripts.VerifyPremiumMessages")
    workingDir(rootProject.projectDir)
    args(providers.gradleProperty("premiumSample").getOrElse(sample17.absolutePath))
    maxHeapSize = "3g"
}

val sample19 = rootProject.file("work/samples/line-26.19.2/base.apk")
val sample20 = rootProject.file("work/samples/line-26.20.0/base.apk")

tasks.register<JavaExec>("verifyNativeMute") {
    dependsOn(tasks.named("classes"))
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("scripts.VerifyNativeMute")
    workingDir(rootProject.projectDir)
    args(listOf(sample20, sample19, sample7, sample18, sample17, patch17).map { it.absolutePath })
    maxHeapSize = "4g"
}

tasks.register<JavaExec>("verifyRecallTrace") {
    dependsOn(tasks.named("classes"))
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("scripts.VerifyRecallTrace")
    workingDir(rootProject.projectDir)
    args(listOf(sample19, sample7, sample18, sample17, patch17).map { it.absolutePath })
    maxHeapSize = "3g"
}

tasks.register<JavaExec>("verifySemanticResolvers") {
    dependsOn(tasks.named("classes"))
    classpath=sourceSets.main.get().runtimeClasspath
    mainClass.set("scripts.VerifySemanticResolvers")
    workingDir(rootProject.projectDir)
    val samples = listOf(sample20, sample19, sample18, sample17, patch17, sample7)
    args(providers.gradleProperty("semanticSamples").getOrElse(samples.joinToString("|") { it.absolutePath }).split("|"))
    maxHeapSize="4g"
}

tasks.register<JavaExec>("verifySemanticMutation") {
    dependsOn(tasks.named("classes"))
    classpath=sourceSets.main.get().runtimeClasspath
    mainClass.set("scripts.VerifySemanticResolvers")
    workingDir(rootProject.projectDir)
    val samples = listOf(sample7, sample18, sample19, sample20)
    val paths = providers.gradleProperty("semanticMutationSamples")
        .getOrElse(samples.joinToString("|") { it.absolutePath }).split("|")
    args(listOf("--rename") + paths)
    maxHeapSize="4g"
}
