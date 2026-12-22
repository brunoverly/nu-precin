package br.com.anima.nuPrecin.cupom;

import java.util.Map;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
@Order(0)
public class CupomAdvice {
  @ExceptionHandler(CupomException.class)
  ResponseEntity<?> receiptError(CupomException ex) {
    return ResponseEntity.status(ex.status)
        .body(Map.of("code", ex.code, "message", ex.getMessage()));
  }
}
