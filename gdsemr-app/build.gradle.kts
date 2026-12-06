plugins {
    application
    id("org.openjfx.javafxplugin") version "0.1.0"
}

dependencies {
    implementation(project(":gdsemr-core"))
    implementation(project(":gdsemr-storage"))
    implementation(project(":gdsemr-parser"))
    
    implementation("org.slf4j:slf4j-simple:2.0.16")

    testImplementation(testFixtures(project(":gdsemr-parser")))
}

javafx {
    version = "21.0.5"
    modules = listOf("javafx.controls", "javafx.fxml")
}

application {
    mainClass.set("com.gdsemr.dexa.app.DexaLauncher")
}
