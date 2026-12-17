import { useCallback, useEffect, useState } from 'react';
import { App, Button, Descriptions, Popover, Space, Tag, Typography } from 'antd';
import { CheckCircleOutlined, CloudServerOutlined, DisconnectOutlined, SyncOutlined, WarningOutlined } from '@ant-design/icons';
import dayjs from 'dayjs';
import { api, errorMessage } from '../api/client';
import type { SyncBilan, SyncEtat } from '../api/types';

/** État de la synchronisation, en un coup d'œil dans la barre du haut. La synchronisation est automatique. */
export function etatSync(e: SyncEtat) {
  const horsLigne = !!e.dernierErreur?.startsWith('Hors ligne');
  if (horsLigne) {
    return { color: 'default', icone: <DisconnectOutlined />, texte: 'Hors ligne',
      detail: e.changementsEnAttente ? `${e.changementsEnAttente} changement(s) gardé(s), envoi dès le retour de la connexion` : 'Tout est enregistré sur ce poste' };
  }
  if (e.dernierErreur) {
    return { color: 'warning', icone: <WarningOutlined />, texte: 'À vérifier', detail: e.dernierErreur };
  }
  if (e.changementsEnAttente > 0) {
    return { color: 'processing', icone: <SyncOutlined spin />, texte: `${e.changementsEnAttente} en attente`, detail: 'Envoi en cours' };
  }
  return { color: 'success', icone: <CheckCircleOutlined />,
    texte: e.derniereSynchro ? `Synchronisé ${dayjs(e.derniereSynchro).format('HH:mm')}` : 'Synchronisé', detail: 'Tout est à jour' };
}

export default function SyncIndicateur() {
  const { message } = App.useApp();
  const [etat, setEtat] = useState<SyncEtat>();
  const [enCours, setEnCours] = useState(false);

  const charger = useCallback(() => {
    api.get<SyncEtat>('/sync/etat').then((r) => setEtat(r.data)).catch(() => undefined);
  }, []);

  useEffect(() => {
    charger();
    const t = window.setInterval(charger, 15000);
    return () => window.clearInterval(t);
  }, [charger]);

  if (!etat || etat.role === 'AUTONOME') return null;

  if (etat.role === 'SERVEUR') {
    return <Tag icon={<CloudServerOutlined />} color="blue">Serveur central</Tag>;
  }

  const s = etatSync(etat);
  const synchroniser = async () => {
    setEnCours(true);
    try {
      const r = await api.post<SyncBilan>('/sync/maintenant');
      if (r.data.reussie) message.success(`Synchronisé : ${r.data.envoyes} envoyé(s), ${r.data.recus} reçu(s)`);
      else message.warning(r.data.message ?? 'Synchronisation impossible pour le moment');
    } catch (e) {
      message.error(errorMessage(e));
    } finally {
      setEnCours(false);
      charger();
    }
  };

  const contenu = (
    <div style={{ maxWidth: 340 }}>
      <Descriptions size="small" column={1} colon={false}>
        <Descriptions.Item label="État">{s.detail}</Descriptions.Item>
        <Descriptions.Item label="Poste">n° {etat.poste.numero ?? '—'}{etat.poste.nom ? ` · ${etat.poste.nom}` : ''}</Descriptions.Item>
        <Descriptions.Item label="Dernière synchro">
          {etat.derniereSynchro ? dayjs(etat.derniereSynchro).format('DD/MM/YYYY HH:mm') : 'jamais'}
        </Descriptions.Item>
        <Descriptions.Item label="En attente">
          {etat.changementsEnAttente} changement(s){etat.fichiersEnAttente ? ` · ${etat.fichiersEnAttente} reçu(s) à transférer` : ''}
        </Descriptions.Item>
      </Descriptions>
      <Typography.Paragraph type="secondary" style={{ fontSize: 12, marginBottom: 8 }}>
        La synchronisation est automatique toutes les 30 secondes. Sans connexion, tout reste enregistré sur ce poste.
      </Typography.Paragraph>
      <Button block icon={<SyncOutlined spin={enCours} />} loading={enCours} onClick={synchroniser}>
        Synchroniser maintenant
      </Button>
    </div>
  );

  return (
    <Popover content={contenu} title="Synchronisation" trigger="click" placement="bottomRight">
      <Space style={{ cursor: 'pointer', marginRight: 16 }}>
        <Tag icon={s.icone} color={s.color} style={{ margin: 0 }}>{s.texte}</Tag>
      </Space>
    </Popover>
  );
}
