plugins {
    `java-test-fixtures`
}

dependencies {
    implementation(project(":gdsemr-core"))
    implementation("org.slf4j:slf4j-api:2.0.16")
    testImplementation("org.slf4j:slf4j-simple:2.0.16")
}
