plugins { id("loft.infra") }

dependencies {
    implementation(project(":shared:kernel"))
    implementation(project(":bulletin:bulletin-app"))
    implementation(project(":bulletin:bulletin-domain"))
    implementation(project(":shared:setting:database"))
    // Members and the account-deletion cleanup go through identity's application layer (CONTEXT_MAP:
    // bulletin -> identity).
    implementation(project(":identity:identity-app"))
}
