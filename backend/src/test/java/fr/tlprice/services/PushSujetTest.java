package fr.tlprice.services;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Apple refuse les sujets VAPID bidons (403 BadJwtToken) : on se rabat sur le site. */
class PushSujetTest {

    private static final String SITE = "https://tlprices.exemple.com/banque/callback";

    @Test
    void sujetValideConserve() {
        assertEquals("mailto:moi@gmail.com", PushService.sujetValide("mailto:moi@gmail.com", SITE));
        assertEquals("https://mon.site", PushService.sujetValide(" https://mon.site ", SITE));
    }

    @Test
    void sujetBidonRemplaceParLeSite() {
        assertEquals("https://tlprices.exemple.com", PushService.sujetValide("mailto:contact@tlprice.local", SITE));
        assertEquals("https://tlprices.exemple.com", PushService.sujetValide("", SITE));
        assertEquals("https://tlprices.exemple.com", PushService.sujetValide("mailto:a@localhost", SITE));
        assertEquals("https://tlprices.exemple.com", PushService.sujetValide("contact@gmail.com", SITE));
    }

    @Test
    void sansSitePublicOnGardeCeQuOnA() {
        assertEquals("mailto:contact@tlprice.local",
            PushService.sujetValide("mailto:contact@tlprice.local", "https://localhost:5173/banque/callback"));
    }
}
