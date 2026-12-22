package org.junit
/** Las pruebas de Android usan JUnit; en el iPhone se pasan con las de Kotlin. */
typealias Test = kotlin.test.Test
typealias Before = kotlin.test.BeforeTest
typealias After = kotlin.test.AfterTest
@Target(AnnotationTarget.PROPERTY_GETTER) annotation class Rule
