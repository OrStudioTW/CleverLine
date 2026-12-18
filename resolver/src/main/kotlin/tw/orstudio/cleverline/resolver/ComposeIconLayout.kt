package tw.orstudio.cleverline.resolver

/** Parameter roles for a verified icon-list call, independent of R8 ordering.
 * The caller must still verify the call graph, mask use and rendering contract. */
data class ComposeIconLayout(
    val mask: Int, val modifier: Int, val composer: Int, val text: Int, val icons: Int,
) {
    companion object {
        fun <T> resolve(parameters: List<T>, mask: T, modifier: T, composer: T,
                        text: T, icons: T): ComposeIconLayout {
            val roles = listOf(mask, modifier, composer, text, icons)
            require(roles.toSet().size == 5) { "Ambiguous Compose icon role types" }
            require(parameters.size == 5 && parameters.toSet() == roles.toSet()) {
                "Unrecognized Compose icon parameters"
            }
            return ComposeIconLayout(parameters.indexOf(mask), parameters.indexOf(modifier),
                parameters.indexOf(composer), parameters.indexOf(text), parameters.indexOf(icons))
        }
    }
}
