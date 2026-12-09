package rs.raf.primeri.ponasanje.file

/** Događaj iz §5.7 (`resource.created`): svojstvo sa drugim JVM imenom i metoda koja po imenu liči na getter, a pravi kopiju. */
data class ResourceCreated(val resourceId: String) {
  @get:JvmName("identifier")
  val identifier: String get() = resourceId

  fun getRevision(value: String) = copy(resourceId = value)
}
