package com.nanya.gestion.justificatif;

import com.nanya.gestion.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class JustificatifService {

    public static final long TAILLE_MAX = 10L * 1024 * 1024;

    /** Délai laissé pour enregistrer l'opération après l'envoi du reçu, avant qu'un reçu non rattaché soit supprimé. */
    public static final Duration DELAI_ORPHELIN = Duration.ofHours(24);

    private static final Logger log = LoggerFactory.getLogger(JustificatifService.class);

    /** Formats acceptés : photos et PDF, reconnus à l'extension du fichier. */
    private static final Map<String, String> TYPES = Map.of(
            "pdf", "application/pdf",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png",
            "webp", "image/webp",
            "gif", "image/gif");

    private final JustificatifRepository repo;
    private final com.nanya.gestion.sync.SyncFichiersService fichiers;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Transactional
    public JustificatifRef enregistrer(MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) {
            throw ApiException.badRequest("Fichier vide");
        }
        if (fichier.getSize() > TAILLE_MAX) {
            throw ApiException.badRequest("Fichier trop volumineux (10 Mo au maximum)");
        }
        String nom = nettoyer(fichier.getOriginalFilename());
        int point = nom.lastIndexOf('.');
        String type = point < 0 ? null : TYPES.get(nom.substring(point + 1).toLowerCase(Locale.ROOT));
        if (type == null) {
            throw ApiException.badRequest("Format non accepté : joignez une photo (JPG, PNG) ou un PDF");
        }
        Justificatif j = new Justificatif();
        j.setNom(nom);
        j.setContentType(type);
        j.setTaille(fichier.getSize());
        try {
            j.setContenu(fichier.getBytes());
        } catch (IOException e) {
            throw ApiException.badRequest("Lecture du fichier impossible");
        }
        j = repo.save(j);
        return new JustificatifRef(j.getId(), j.getNom());
    }

    /**
     * Le reçu avec son fichier. Mode hybride : si le reçu a été saisi sur un autre poste et que son fichier
     * n'est pas encore arrivé, il est demandé tout de suite au serveur central.
     */
    @Transactional
    public Justificatif lire(Long id) {
        Justificatif j = repo.findById(id).orElseThrow(() -> ApiException.notFound("Justificatif"));
        if (!j.isContenuPresent()) {
            boolean arrive = false;
            try {
                arrive = fichiers.telecharger(j.getUuid());
            } catch (RuntimeException e) {
                log.info("Reçu {} : serveur injoignable ({})", j.getUuid(), e.getMessage());
            }
            if (!arrive) {
                throw new ApiException(org.springframework.http.HttpStatus.NOT_FOUND,
                        "Le fichier de ce reçu n'est pas encore arrivé sur ce poste : il sera téléchargé automatiquement "
                                + "dès que la connexion le permet");
            }
            repo.flush();
            entityManager.refresh(j);
        }
        return j;
    }

    /**
     * Vérifie le justificatif envoyé avec une opération et renvoie la pièce jointe à enregistrer
     * (le nom est relu dans la base, pas repris de la requête).
     */
    @Transactional(readOnly = true)
    public PieceJointe pieceJointe(JustificatifRef ref) {
        if (ref == null || ref.id() == null) {
            return null;
        }
        return PieceJointe.of(repo.findRef(ref.id()).orElseThrow(() -> ApiException.notFound("Justificatif")));
    }

    /** Nettoyage 2 minutes après le démarrage, puis toutes les 6 heures. */
    @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT6H")
    public void nettoyerOrphelins() {
        try {
            supprimerOrphelins(Instant.now().minus(DELAI_ORPHELIN));
        } catch (RuntimeException e) {
            log.warn("Nettoyage des justificatifs non rattachés impossible : {}", e.getMessage());
        }
    }

    @Transactional
    public int supprimerOrphelins(Instant limite) {
        java.util.List<Long> ids = repo.orphelins(limite);
        repo.deleteAllById(ids);
        int n = ids.size();
        if (n > 0) {
            log.info("{} justificatif(s) non rattaché(s) supprimé(s)", n);
        }
        return n;
    }

    private static String nettoyer(String nom) {
        if (nom == null || nom.isBlank()) {
            return "justificatif";
        }
        String n = nom.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").trim();
        if (n.length() > 200) {
            int point = n.lastIndexOf('.');
            String ext = point < 0 ? "" : n.substring(point);
            n = n.substring(0, 200 - ext.length()) + ext;
        }
        return n.isEmpty() ? "justificatif" : n;
    }
}
