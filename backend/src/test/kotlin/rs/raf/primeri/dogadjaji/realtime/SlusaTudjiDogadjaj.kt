package rs.raf.primeri.dogadjaji.realtime

import rs.raf.primeri.dogadjaji.file.UploadCompleted

/** Probni kod za kontrolni test A3: Real-time prima File događaj koji mu katalog §5.7 ne namenjuje. */
class SlusaTudjiDogadjaj {
  fun on(dogadjaj: UploadCompleted): String = dogadjaj.uploadId
}
