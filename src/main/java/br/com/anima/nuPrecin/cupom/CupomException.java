package br.com.anima.nuPrecin.cupom;

public class CupomException extends RuntimeException {
  public final int status;
  public final String code;

  public CupomException(int status, String code, String message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}
