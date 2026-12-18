package tw.orstudio.cleverline.resolver

import org.junit.Assert.assertEquals
import org.junit.Test

class ComposeIconLayoutTest {
    private fun <T> permutations(items: List<T>): List<List<T>> =
        if (items.isEmpty()) listOf(emptyList()) else items.flatMap { item ->
            permutations(items - item).map { listOf(item) + it }
        }

    @Test fun everyPermutationPreservesArgumentsAndOnlyChangesTheIconListAndMask() {
        val roles = listOf("mask", "modifier", "composer", "text", "icons")
        val all = permutations(roles)
        assertEquals(120, all.size)
        for (parameters in all) {
            val layout = ComposeIconLayout.resolve(parameters, "mask", "modifier", "composer", "text", "icons")
            val values = mapOf("mask" to 1023, "modifier" to Any(), "composer" to Any(),
                "text" to "native label", "icons" to listOf("native"))
            val args = parameters.map { values.getValue(it) }.toMutableList()
            assertEquals(values["modifier"], args[layout.modifier])
            assertEquals(values["composer"], args[layout.composer])
            assertEquals(values["text"], args[layout.text])
            assertEquals(listOf("native"), args[layout.icons])
            args[layout.icons] = listOf("native", "module")
            args[layout.mask] = (args[layout.mask] as Int and 896.inv()) or 256
            val after = parameters.zip(args).toMap()
            assertEquals(listOf("native", "module"), after["icons"])
            assertEquals(383, after["mask"])
            for (role in listOf("modifier", "composer", "text")) assertEquals(values[role], after[role])
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun duplicateTypesCannotStandInForMissingRoles() {
        ComposeIconLayout.resolve(listOf("I", "M", "C", "S", "S"), "I", "M", "C", "S", "L")
    }

    @Test(expected = IllegalArgumentException::class)
    fun additionalParametersNeedANewContract() {
        ComposeIconLayout.resolve(listOf("I", "M", "C", "S", "L", "Z"), "I", "M", "C", "S", "L")
    }

    @Test(expected = IllegalArgumentException::class)
    fun aliasedRoleTypesAreRejected() {
        ComposeIconLayout.resolve(listOf("I", "M", "C", "S", "L"), "I", "M", "C", "S", "S")
    }
}
