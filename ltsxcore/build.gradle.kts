plugins {
    id("net.fabricmc.fabric-loom")
}

dependencies {
    compileOnly("net.luckperms:api:${property("luckperms_api_version")}")
}
