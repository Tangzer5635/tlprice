package fr.tlprice.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.List;

@Getter
@AllArgsConstructor
public class StatutBanqueDto {
    /** Application ID + cle privee fournis ? */
    private boolean configuree;
    private String applicationId;
    /** Banque choisie pour la prochaine connexion. */
    private String nomBanque;
    private String paysBanque;
    /** Au moins une banque connectee avec un consentement en cours ? */
    private boolean connectee;
    /** Fin du consentement le plus proche. */
    private OffsetDateTime validUntil;
    /** Les banques connectees. */
    private List<Connexion> connexions;

    public record Connexion(Long id, String nomBanque, String paysBanque, OffsetDateTime validUntil,
                            boolean valide, int comptes) {}
}
