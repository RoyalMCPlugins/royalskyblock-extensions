// MythicMobs adapter: the easy one. MythicMobs publishes a real, compilable API artifact, so unlike
// the eco adapters this binds with actual types — no reflection.
repositories {
    maven("https://mvn.lumine.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.lumine:Mythic-Dist:5.13.0") { isTransitive = false }

    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    // YamlConfiguration, for the config test
    testImplementation("io.papermc.paper:paper-api:${rootProject.property("paper-version")}")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    archiveFileName.set("MythicMobs.jar")
}
