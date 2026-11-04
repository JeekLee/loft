plugins { id("loft.domain") }

dependencies {
    // VoiceErrorCode implements ErrorCode; records use @CheckReturnValue.
    api(project(":shared-kernel"))
}
