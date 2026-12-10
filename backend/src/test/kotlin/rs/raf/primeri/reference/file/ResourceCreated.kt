package rs.raf.primeri.reference.file

/** Događaj iz kataloga §5.7 (`resource.created`): izvor je File, Real-time ga samo sluša. */
data class ResourceCreated(val resourceId: String) {
  fun getRevision(value: String) = copy(resourceId = value)
}
