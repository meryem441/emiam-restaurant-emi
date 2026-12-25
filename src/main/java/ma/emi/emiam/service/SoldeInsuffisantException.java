package ma.emi.emiam.service;

import ma.emi.emiam.Fmt;

import java.math.BigDecimal;

public class SoldeInsuffisantException extends BusinessException {
    public final BigDecimal manque;
    public SoldeInsuffisantException(BigDecimal manque) {
        super("Il vous manque " + Fmt.dh(manque));
        this.manque = manque;
    }
}
