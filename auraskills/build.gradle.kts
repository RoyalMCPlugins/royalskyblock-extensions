// AuraSkills adapter: Java only, against AuraSkills' published API.
dependencies {
    compileOnly("dev.aurelium:auraskills-api:2.4.1") { isTransitive = false }
}

tasks.jar {
    archiveFileName.set("AuraSkills.jar")
}
