plugins { kotlin("jvm") }

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies { implementation("com.android.tools.smali:smali-dexlib2:3.0.9") }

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
