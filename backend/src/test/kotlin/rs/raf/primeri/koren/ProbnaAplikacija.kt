package rs.raf.primeri.koren

import org.springframework.boot.autoconfigure.SpringBootApplication

/** Klasa aplikacije i ono što je u njenom fajlu (`main`, tj. `ProbnaAplikacijaKt`) smeju biti u osnovnom paketu. */
@SpringBootApplication
class ProbnaAplikacija

fun main() = println(ProbnaAplikacija::class.simpleName)
