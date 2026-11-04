// setting:* modules bundle infrastructure dependencies (and resources such as Flyway migrations) that BC infra
// modules share. No BC code lives here.
plugins {
    `java-library`
    id("loft.java-conventions")
}
