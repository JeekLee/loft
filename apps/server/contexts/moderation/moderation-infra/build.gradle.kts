plugins { id("loft.infra") }

dependencies {
    implementation(project(":world:world-api"))
    implementation(project(":shared:kernel"))
    implementation(project(":moderation:moderation-app"))
    implementation(project(":moderation:moderation-domain"))
    implementation(project(":shared:setting:database"))
    // Members and the account-deletion cleanup go through identity's application layer (CONTEXT_MAP:
    // moderation -> identity).
    implementation(project(":identity:identity-app"))
    implementation(project(":studio:studio-app"))
    // The report context is stored as jsonb.
    implementation(libs.jackson.databind)
}
