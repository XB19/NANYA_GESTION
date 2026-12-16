import { Alert } from 'antd';
import { useNavigate } from 'react-router-dom';
import { useApi } from '../hooks/useApi';
import type { Tampon } from '../api/types';
import { fcfa } from '../utils/format';

/** Alerte affichée quand le solde tampon des ventes est passé sous zéro. */
export default function TamponAlerte({ solde, lien = true }: { solde?: number; lien?: boolean }) {
  const navigate = useNavigate();
  const { data } = useApi<Tampon>(solde === undefined ? '/ventes/tampon' : null);
  const valeur = solde ?? data?.soldeActuel;
  if (valeur == null || valeur >= 0) return null;
  return (
    <Alert type="error" showIcon style={{ marginBottom: 16 }}
      message={`Solde tampon négatif : ${fcfa(valeur)}`}
      description="Les remises accordées sous le prix standard dépassent les surplus mis de côté : trop de pertes sur les prix de vente."
      action={lien ? <a onClick={() => navigate('/ventes/situation')}>Voir le détail</a> : undefined} />
  );
}
