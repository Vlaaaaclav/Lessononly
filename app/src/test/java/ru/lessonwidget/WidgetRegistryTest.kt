package ru.lessonwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WidgetRegistryTest {
    @Test
    fun allWidgetTypesHaveUniqueProvidersAndDescriptions() {
        assertEquals(WidgetType.entries.toSet(), WidgetRegistry.definitions.map { it.type }.toSet())
        assertEquals(
            WidgetRegistry.definitions.size,
            WidgetRegistry.definitions.map { it.providerClassName }.toSet().size,
        )
        WidgetRegistry.definitions.forEach { definition ->
            assertNotEquals("", definition.title)
            assertNotEquals("", definition.description)
            assertEquals(definition.type, WidgetRegistry.typeForProvider(definition.providerClassName))
        }
    }

    @Test
    fun unknownProviderIsRejected() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            WidgetRegistry.typeForProvider("other.Provider")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            WidgetRegistry.typeForProvider(null)
        }
    }
}
