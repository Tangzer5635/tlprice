package fr.tlprice.services;

import java.text.Normalizer;
import fr.tlprice.entities.Categorie;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Devine, au seul nom de la transaction, qu un debit est un abonnement :
 * marchands connus (streaming, telephonie, energie, assurance, sport...) et
 * prelevements SEPA, qui sont presque toujours des engagements recurrents.
 *
 * Ce n est qu une supposition affichee sur l ecran d import : c est
 * l utilisateur qui decide de l ajouter ou non.
 */
public final class AbonnementsConnus {

    /** Mot-cle (normalise, mots entiers) -> nom affiche. L ordre compte : le plus precis d abord. */
    private static final Map<String, String> CONNUS = new LinkedHashMap<>();

    /** Categorie des marchands connus (par nom affiche) ; Abonnements par defaut. */
    private static final Map<String, Categorie> CATEGORIES = new HashMap<>();

    static {
        // Streaming, musique, video
        connu("Netflix", "netflix");
        connu("Spotify", "spotify");
        connu("Deezer", "deezer");
        connu("Disney+", "disney plus", "disneyplus", "disney");
        connu("Canal+", "canal plus", "canalplus", "canal");
        connu("Prime Video", "prime video", "primevideo", "amazon prime", "amzn prime", "prime");
        connu("YouTube Premium", "youtube", "google youtube");
        connu("Crunchyroll", "crunchyroll");
        connu("DAZN", "dazn");
        connu("Molotov", "molotov");
        connu("Twitch", "twitch");
        connu("Audible", "audible");
        connu("Apple", "apple com bill", "itunes", "icloud", "apple com");
        connu("Google", "google one", "google play", "google storage");
        connu("PlayStation Plus", "playstation", "sony interactive", "psn");
        connu("Xbox Game Pass", "xbox", "game pass");
        connu("Nintendo Switch Online", "nintendo");
        connu("Discord Nitro", "discord");
        connu("Patreon", "patreon");
        // Telephonie, internet
        connu("Free", "free mobile", "free telecom", "freebox", "free");
        connu("RED by SFR", "red by sfr");
        connu("SFR", "sfr");
        connu("Sosh", "sosh");
        connu("Orange", "orange");
        connu("Bouygues Telecom", "bouygues telecom", "bouygues");
        connu("B&You", "b you");
        // Energie, eau
        connu("EDF", "edf");
        connu("Engie", "engie");
        connu("TotalEnergies", "totalenergies", "total energies", "total direct energie");
        connu("Ekwateur", "ekwateur");
        connu("Veolia", "veolia");
        connu("Saur", "saur");
        connu("Suez", "suez eau", "suez");
        // Assurance, mutuelle, banque
        connu("Assurance", "assurance", "assurances");
        connu("Mutuelle", "mutuelle");
        connu("MAIF", "maif");
        connu("MACIF", "macif");
        connu("Matmut", "matmut");
        connu("AXA", "axa");
        connu("Allianz", "allianz");
        connu("Groupama", "groupama");
        connu("GMF", "gmf");
        connu("Alan", "alan");
        connu("Luko", "luko");
        connu("Cotisation bancaire", "cotisation", "cotis", "frais tenue", "eurocompte");
        // Logement, transport
        connu("Loyer", "loyer");
        connu("Navigo", "navigo", "comutitres");
        connu("Uber One", "uber one");
        connu("Deliveroo Plus", "deliveroo plus");
        // Sport
        connu("Basic-Fit", "basic fit", "basicfit");
        connu("Fitness Park", "fitness park");
        connu("Keepcool", "keepcool");
        connu("Neoness", "neoness");
        connu("On Air", "on air fitness");
        connu("Salle de sport", "fitness", "gym");
        // Logiciels, IA, cloud
        connu("ChatGPT", "chatgpt", "openai");
        connu("Claude", "anthropic", "claude ai");
        connu("Adobe", "adobe");
        connu("Microsoft 365", "microsoft", "msft", "office 365");
        connu("Dropbox", "dropbox");
        connu("Notion", "notion");
        connu("GitHub", "github");
        connu("Canva", "canva");
        connu("LinkedIn Premium", "linkedin");
        connu("Hostinger", "hostinger");
        connu("OVHcloud", "ovh", "ovhcloud");
        connu("Cloudflare", "cloudflare");
        connu("Ionos", "ionos");
        connu("Vercel", "vercel");
        // Presse
        connu("Le Monde", "le monde");
        connu("Mediapart", "mediapart");
        connu("Kindle Unlimited", "kindle");
        // Rencontres
        connu("Tinder", "tinder");
        connu("Bumble", "bumble");
    }

    static {
        for (String n : new String[]{"EDF", "Engie", "TotalEnergies", "Ekwateur", "Veolia", "Saur", "Suez"}) CATEGORIES.put(n, Categorie.ENERGIE);
        for (String n : new String[]{"Free", "RED by SFR", "SFR", "Sosh", "Orange", "Bouygues Telecom", "B&You"}) CATEGORIES.put(n, Categorie.TELEPHONIE);
        for (String n : new String[]{"Assurance", "Mutuelle", "MAIF", "MACIF", "Matmut", "AXA", "Allianz", "Groupama", "GMF", "Alan", "Luko"}) CATEGORIES.put(n, Categorie.ASSURANCES);
        for (String n : new String[]{"Cotisation bancaire"}) CATEGORIES.put(n, Categorie.FRAIS_BANCAIRES);
        for (String n : new String[]{"Loyer"}) CATEGORIES.put(n, Categorie.LOGEMENT);
        for (String n : new String[]{"Navigo"}) CATEGORIES.put(n, Categorie.TRANSPORT);
        for (String n : new String[]{"Basic-Fit", "Fitness Park", "Keepcool", "Neoness", "On Air", "Salle de sport"}) CATEGORIES.put(n, Categorie.SPORT);
    }

    private static void connu(String nom, String... motsCles) {
        for (String m : motsCles) CONNUS.putIfAbsent(m, nom);
    }

    private AbonnementsConnus() {}

    /**
     * Nom de l abonnement suppose, ou vide si rien dans le libelle n evoque
     * un engagement recurrent.
     */
    public static Optional<String> deviner(String libelle) {
        if (libelle == null || libelle.isBlank()) return Optional.empty();
        String texte = " " + normaliser(libelle) + " ";

        for (var e : CONNUS.entrySet()) {
            if (texte.contains(" " + e.getKey() + " ")) return Optional.of(e.getValue());
        }

        // Un prelevement SEPA est presque toujours un engagement recurrent :
        // on propose le nom du creancier tel qu il apparait.
        if (texte.contains(" prlv ") || texte.contains(" prelevement ")) {
            String nom = DetectionAbonnements.joliLibelle(NormalisationLibelle.motifDe(libelle));
            return Optional.of(nom);
        }
        return Optional.empty();
    }

    /** Categorie a proposer pour un nom renvoye par deviner(). */
    public static Categorie categorie(String nom) {
        return nom == null ? Categorie.ABONNEMENTS : CATEGORIES.getOrDefault(nom, Categorie.ABONNEMENTS);
    }

    /** Minuscules, sans accents, chiffres et ponctuation remplaces par des espaces. */
    static String normaliser(String libelle) {
        return Normalizer.normalize(libelle, Normalizer.Form.NFD)
            .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
            .toLowerCase()
            .replaceAll("[^a-z]+", " ")
            .trim();
    }
}
