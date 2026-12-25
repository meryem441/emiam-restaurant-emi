package ma.emi.emiam.service;

/** Erreur de règle de gestion : son message est affiché tel quel à l'utilisateur (en français). */
public class BusinessException extends RuntimeException {
    public BusinessException(String message) { super(message); }
}
