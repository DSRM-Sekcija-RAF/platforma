package rs.raf.dsrm.api

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import java.util.UUID
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Dodaje `X-Request-Id` zaglavlje na svaki HTTP odgovor (§9.1: id zahteva ide u zaglavlje, ne u telo).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestIdFilter : OncePerRequestFilter() {

  override fun doFilterInternal(
    request: HttpServletRequest,
    response: HttpServletResponse,
    filterChain: FilterChain,
  ) {
    val requestId = UUID.randomUUID().toString()
    response.setHeader("X-Request-Id", requestId)
    filterChain.doFilter(request, response)
  }
}
