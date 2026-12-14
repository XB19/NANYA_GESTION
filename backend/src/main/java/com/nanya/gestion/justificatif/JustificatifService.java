package com.nanya.gestion.justificatif;

import com.nanya.gestion.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class JustificatifService {

    public static final long TAILLE_MAX = 10L * 1024 * 1024;

    /** Formats acceptés : photos et PDF, reconnus à l'extension du fichier. */
    private static final Map<String, String> TYPES = Map.of(
            "pdf", "application/pdf",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png",
            "webp", "image/webp",
            "gif", "image/gif");

    private final JustificatifRepository repo;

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

    @Transactional(readOnly = true)
    public Justificatif lire(Long id) {
        return repo.findById(id).orElseThrow(() -> ApiException.notFound("Justificatif"));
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
