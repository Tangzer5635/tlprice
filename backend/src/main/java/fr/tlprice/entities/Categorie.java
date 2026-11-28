package fr.tlprice.entities;

/**
 * Categories des mouvements. Les valeurs historiques (LOGEMENT, ALIMENTATION,
 * TRANSPORT, ABONNEMENTS, SANTE, LOISIRS, REVENUS, EPARGNE, AUTRE) sont
 * conservees telles quelles : elles sont stockees en base sous ce nom.
 */
public enum Categorie {
    // Depenses fixes
    LOGEMENT, ENERGIE, TELEPHONIE, ASSURANCES, ABONNEMENTS, IMPOTS, FRAIS_BANCAIRES,
    // Vie courante
    ALIMENTATION, RESTAURANTS, TRANSPORT, VOITURE, SANTE, SHOPPING, ANIMAUX, ENFANTS,
    // Plaisirs
    LOISIRS, SPORT, VOYAGES, CADEAUX, EDUCATION,
    // Entrees et mouvements internes
    REVENUS, REMBOURSEMENTS, EPARGNE,
    AUTRE
}
