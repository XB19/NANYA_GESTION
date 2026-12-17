package com.nanya.gestion.sync;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Fichiers des reçus (photos, PDF), échangés à part des données : les données passent vite même avec une
 * connexion faible, les fichiers suivent par petits envois. Un reçu ouvert avant l'arrivée de son fichier
 * est demandé tout de suite au serveur.
 */
@Service
@RequiredArgsConstructor
public class SyncFichiersService {

    private static final Logger log = LoggerFactory.getLogger(SyncFichiersService.class);
    /** Par synchronisation, dans chaque sens : le reste passe aux synchronisations suivantes. */
    static final int FICHIERS_PAR_PASSAGE = 10;

    private final SyncProperties props;
    private final JdbcTemplate jdbc;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public record Transfert(int envoyes, int recus) {
    }

    /** Sur un poste : envoie les fichiers saisis ici, puis télécharge ceux saisis ailleurs. */
    public Transfert transferer() {
        if (!props.estPoste()) return new Transfert(0, 0);
        int envoyes = 0;
        for (Object[] j : jdbc.query("select uuid, contenu from justificatif where contenu_present = true "
                        + "and contenu_envoye = false order by id limit ?",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getBytes(2)}, FICHIERS_PAR_PASSAGE)) {
            if (envoyer((UUID) j[0], (byte[]) j[1])) {
                jdbc.update("update justificatif set contenu_envoye = true where uuid = ?", j[0]);
                envoyes++;
            }
        }
        int recus = 0;
        for (UUID u : jdbc.queryForList("select uuid from justificatif where contenu_present = false order by id limit ?",
                UUID.class, FICHIERS_PAR_PASSAGE)) {
            if (telecharger(u)) recus++;
        }
        return new Transfert(envoyes, recus);
    }

    /** Fichiers pas encore envoyés ou pas encore reçus sur ce poste. */
    public long enAttente() {
        Long n = jdbc.queryForObject("select count(*) from justificatif where contenu_present = false "
                + "or (contenu_envoye = false and ?)", Long.class, props.estPoste());
        return n == null ? 0 : n;
    }

    /**
     * Télécharge tout de suite le fichier d'un reçu (ouverture d'un reçu pas encore arrivé).
     * @return vrai si le fichier est maintenant dans la base
     */
    public boolean telecharger(UUID uuid) {
        if (!props.estPoste()) return false;
        try {
            HttpResponse<byte[]> r = http.send(requete("/api/sync/serveur/fichiers/" + uuid).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            if (r.statusCode() != 200) {
                return false; // pas encore sur le serveur
            }
            Long taille = jdbc.queryForObject("select taille from justificatif where uuid = ?", Long.class, uuid);
            if (taille != null && taille != r.body().length) {
                log.warn("Fichier {} incomplet ({} octets au lieu de {}), nouvel essai plus tard", uuid, r.body().length, taille);
                return false;
            }
            return jdbc.update("update justificatif set contenu = ?, contenu_present = true where uuid = ?", r.body(), uuid) > 0;
        } catch (IOException e) {
            throw new SyncClientService.HorsLigne(e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private boolean envoyer(UUID uuid, byte[] contenu) {
        try {
            HttpResponse<String> r = http.send(requete("/api/sync/serveur/fichiers/" + uuid)
                            .header("Content-Type", "application/octet-stream")
                            .PUT(HttpRequest.BodyPublishers.ofByteArray(contenu)).build(),
                    HttpResponse.BodyHandlers.ofString());
            return r.statusCode() == 200; // 404 : la fiche du reçu n'est pas encore arrivée, on réessaiera
        } catch (IOException e) {
            throw new SyncClientService.HorsLigne(e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private HttpRequest.Builder requete(String chemin) {
        return HttpRequest.newBuilder(URI.create(props.getServeurUrl().replaceAll("/+$", "") + chemin))
                .timeout(Duration.ofMinutes(3))
                .header("X-Sync-Cle", props.getCle() == null ? "" : props.getCle());
    }

    // ------------------------------------------------------------------ côté serveur

    /** Serveur : reçoit le fichier d'un reçu dont la fiche est déjà arrivée. */
    public boolean recevoirSurServeur(UUID uuid, byte[] contenu) {
        List<Long> t = jdbc.queryForList("select taille from justificatif where uuid = ?", Long.class, uuid);
        if (t.isEmpty()) return false;
        if (t.get(0) != contenu.length) {
            throw new IllegalArgumentException("Fichier incomplet : " + contenu.length + " octets au lieu de " + t.get(0));
        }
        jdbc.update("update justificatif set contenu = ?, contenu_present = true where uuid = ?", contenu, uuid);
        return true;
    }

    /** Serveur : fichier d'un reçu, ou null s'il n'est pas encore arrivé. */
    public byte[] lireSurServeur(UUID uuid) {
        List<byte[]> l = jdbc.query("select contenu from justificatif where uuid = ? and contenu_present = true",
                (rs, i) -> rs.getBytes(1), uuid);
        return l.isEmpty() ? null : l.get(0);
    }
}
