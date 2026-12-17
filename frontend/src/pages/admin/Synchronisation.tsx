import { useCallback, useEffect, useState } from 'react';
import { Alert, App, Button, Card, Col, Descriptions, Empty, Form, Input, Radio, Row, Space, Table, Tag, Typography } from 'antd';
import { ApiOutlined, HistoryOutlined, SaveOutlined, SyncOutlined } from '@ant-design/icons';
import dayjs from 'dayjs';
import PageHeader from '../../components/PageHeader';
import { api, errorMessage } from '../../api/client';
import { useApi } from '../../hooks/useApi';
import type { SyncBilan, SyncEtat, SyncRole } from '../../api/types';
import { etatSync } from '../../components/SyncIndicateur';

interface Reglages { role: SyncRole; serveurUrl?: string | null; cleDefinie: boolean; modifiable: boolean }
interface Difference { champ: string; gardee?: string | null; ecartee?: string | null }
interface Conflit {
  id: number; entite: string; libelle: string; horodatage: string; gardeePar: string; ecarteeDe: string;
  motif?: string; differences: Difference[];
}

const ENTITES: Record<string, string> = {
  AppUser: 'Utilisateur', Parametre: 'Paramètre', CompteComptable: 'Compte comptable', Camion: 'Camion',
  Client: 'Client', Intermediaire: 'Intermédiaire', Employe: 'Employé', Justificatif: 'Reçu', Conge: 'Congé',
  AvanceSalaire: 'Avance sur salaire', BulletinPaie: 'Bulletin de paie', Versement: 'Versement',
  BonCommande: 'Bon de commande', BonEnlevement: "Bon d'enlèvement", BonChargement: 'Bon de chargement',
  PrixStandard: 'Prix standard', Voyage: 'Voyage', Incident: 'Incident', DepenseCamion: 'Dépense camion',
  MouvementTresorerie: 'Mouvement de trésorerie', ImportSage: 'Import Sage', Ecriture: 'Écriture comptable',
};

/** « prixLivre » -> « Prix livre » : nom de champ lisible. */
const champ = (c: string) => {
  const t = c.replace(/([A-Z])/g, ' $1').toLowerCase().trim();
  return t.charAt(0).toUpperCase() + t.slice(1);
};

export default function Synchronisation() {
  const { message } = App.useApp();
  const [form] = Form.useForm();
  const { data: etat, reload: rechargerEtat } = useApi<SyncEtat>('/sync/etat');
  const [reglages, setReglages] = useState<Reglages>();
  const [conflits, setConflits] = useState<Conflit[]>();
  const [erreurConflits, setErreurConflits] = useState<string>();
  const [occupe, setOccupe] = useState<string>();
  const role = Form.useWatch('role', form) as SyncRole | undefined;

  const chargerReglages = useCallback(async () => {
    const r = await api.get<Reglages>('/sync/reglages');
    setReglages(r.data);
    form.setFieldsValue({ role: r.data.role === 'SERVEUR' ? 'POSTE' : r.data.role, serveurUrl: r.data.serveurUrl, cle: '' });
  }, [form]);

  const chargerConflits = useCallback(async () => {
    try {
      const r = await api.get<Conflit[]>('/sync/conflits');
      setConflits(r.data);
      setErreurConflits(undefined);
    } catch (e) {
      setConflits([]);
      setErreurConflits(errorMessage(e));
    }
  }, []);

  useEffect(() => {
    chargerReglages().catch((e) => message.error(errorMessage(e)));
    chargerConflits();
  }, [chargerReglages, chargerConflits, message]);

  const tester = async () => {
    const v = await form.validateFields();
    setOccupe('test');
    try {
      const r = await api.post<{ message: string }>('/sync/tester', v);
      message.success(r.data.message);
    } catch (e) {
      message.error(errorMessage(e));
    } finally {
      setOccupe(undefined);
    }
  };

  const enregistrer = async () => {
    const v = await form.validateFields();
    setOccupe('save');
    try {
      await api.put('/sync/reglages', v);
      message.success(v.role === 'POSTE' ? 'Poste relié au serveur central : la synchronisation démarre' : 'Poste autonome');
      await chargerReglages();
      rechargerEtat();
      chargerConflits();
    } catch (e) {
      message.error(errorMessage(e));
    } finally {
      setOccupe(undefined);
    }
  };

  const synchroniser = async () => {
    setOccupe('sync');
    try {
      const r = await api.post<SyncBilan>('/sync/maintenant');
      if (r.data.reussie) message.success(`Synchronisé : ${r.data.envoyes} envoyé(s), ${r.data.recus} reçu(s)`);
      else message.warning(r.data.message ?? 'Synchronisation impossible pour le moment');
    } catch (e) {
      message.error(errorMessage(e));
    } finally {
      setOccupe(undefined);
      rechargerEtat();
      chargerConflits();
    }
  };

  const s = etat && etat.role === 'POSTE' ? etatSync(etat) : undefined;

  return (
    <>
      <PageHeader title="Synchronisation"
        subtitle="Travail en local, même sans internet ; échange automatique avec le serveur central dès que la connexion est là" />

      <Row gutter={[16, 16]}>
        <Col xs={24} xl={10}>
          <Card title="État" bordered={false}
            extra={etat?.role === 'POSTE' && (
              <Button icon={<SyncOutlined spin={occupe === 'sync'} />} loading={occupe === 'sync'} onClick={synchroniser}>
                Synchroniser maintenant
              </Button>
            )}>
            {etat && (
              <Descriptions column={1} size="small">
                <Descriptions.Item label="Mode">
                  {etat.role === 'AUTONOME' && <Tag>Autonome (pas de serveur central)</Tag>}
                  {etat.role === 'POSTE' && <Tag color="blue">Poste relié au serveur central</Tag>}
                  {etat.role === 'SERVEUR' && <Tag color="purple">Serveur central</Tag>}
                </Descriptions.Item>
                {s && <Descriptions.Item label="Situation"><Tag icon={s.icone} color={s.color}>{s.texte}</Tag> {s.detail}</Descriptions.Item>}
                {etat.role !== 'SERVEUR' && (
                  <Descriptions.Item label="Ce poste">
                    {etat.poste.numero ? `n° ${etat.poste.numero}` : 'pas encore enregistré'}{etat.poste.nom ? ` · ${etat.poste.nom}` : ''}
                  </Descriptions.Item>
                )}
                {etat.serveurUrl && <Descriptions.Item label="Serveur">{etat.serveurUrl}</Descriptions.Item>}
                {etat.role === 'POSTE' && (
                  <>
                    <Descriptions.Item label="Dernière synchro">
                      {etat.derniereSynchro ? dayjs(etat.derniereSynchro).format('DD/MM/YYYY à HH:mm:ss') : 'jamais'}
                    </Descriptions.Item>
                    <Descriptions.Item label="En attente d'envoi">{etat.changementsEnAttente} changement(s)</Descriptions.Item>
                    <Descriptions.Item label="Reçus à transférer">
                      {etat.fichiersEnAttente ? `${etat.fichiersEnAttente} fichier(s), envoyés ou reçus par petits lots` : 'aucun'}
                    </Descriptions.Item>
                  </>
                )}
              </Descriptions>
            )}
            <Alert type="info" showIcon style={{ marginTop: 12 }}
              message="Aucune validation n'est nécessaire"
              description="Les changements partent et arrivent tout seuls toutes les 30 secondes. Si un même élément a été modifié à deux endroits pendant une coupure, la saisie la plus récente est appliquée partout ; l'autre version reste consultable dans l'historique ci-dessous." />
          </Card>
        </Col>

        <Col xs={24} xl={14}>
          <Card title="Connexion au serveur central" bordered={false}>
            {reglages && !reglages.modifiable ? (
              <Alert type="info" showIcon message="Ce serveur est le serveur central : il se règle à l'installation sur le VPS." />
            ) : (
              <Form form={form} layout="vertical" requiredMark={false}>
                <Form.Item name="role" label="Mode de ce poste">
                  <Radio.Group>
                    <Radio.Button value="AUTONOME">Autonome</Radio.Button>
                    <Radio.Button value="POSTE">Relié au serveur central</Radio.Button>
                  </Radio.Group>
                </Form.Item>
                {role === 'POSTE' && (
                  <>
                    <Form.Item name="serveurUrl" label="Adresse du serveur central"
                      rules={[{ required: true, message: 'Adresse obligatoire' },
                        { pattern: /^https?:\/\/\S+$/i, message: 'Exemple : https://gestion.nanya.tg' }]}>
                      <Input placeholder="https://gestion.nanya.tg" />
                    </Form.Item>
                    <Form.Item name="cle" label="Clé de synchronisation"
                      extra={reglages?.cleDefinie ? 'Laisser vide pour garder la clé actuelle' : 'Fournie lors de l\'installation du serveur'}
                      rules={[{ required: !reglages?.cleDefinie, message: 'Clé obligatoire' },
                        { min: 16, message: '16 caractères minimum' }]}>
                      <Input.Password placeholder={reglages?.cleDefinie ? '•••••••• (inchangée)' : ''} autoComplete="new-password" />
                    </Form.Item>
                  </>
                )}
                <Space>
                  {role === 'POSTE' && (
                    <Button icon={<ApiOutlined />} loading={occupe === 'test'} onClick={tester}>Tester la connexion</Button>
                  )}
                  <Button type="primary" icon={<SaveOutlined />} loading={occupe === 'save'} onClick={enregistrer}>Enregistrer</Button>
                </Space>
              </Form>
            )}
          </Card>
        </Col>
      </Row>

      <Card bordered={false} style={{ marginTop: 16 }}
        title={<Space><HistoryOutlined />Historique des conflits</Space>}
        extra={<Typography.Text type="secondary">Pour information : la version la plus récente a déjà été appliquée</Typography.Text>}>
        {erreurConflits ? (
          <Alert type="warning" showIcon message={erreurConflits} />
        ) : (
          <Table<Conflit> rowKey="id" size="small" dataSource={conflits ?? []} loading={!conflits} pagination={{ pageSize: 10 }}
            locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Aucun conflit : tout s'est synchronisé sans désaccord" /> }}
            expandable={{
              expandedRowRender: (c) => (
                <Table<Difference> rowKey="champ" size="small" pagination={false} dataSource={c.differences}
                  columns={[
                    { title: 'Champ', dataIndex: 'champ', render: champ, width: 200 },
                    { title: `Version gardée (${c.gardeePar})`, dataIndex: 'gardee', render: (v) => v ?? <Typography.Text type="secondary">vide</Typography.Text> },
                    { title: `Version écartée (${c.ecarteeDe})`, dataIndex: 'ecartee', render: (v) => v ?? <Typography.Text type="secondary">vide</Typography.Text> },
                  ]} />
              ),
            }}
            columns={[
              { title: 'Date', dataIndex: 'horodatage', render: (d) => dayjs(d).format('DD/MM/YYYY HH:mm'), width: 140 },
              { title: 'Élément', key: 'el', render: (_, c) => <><Tag>{ENTITES[c.entite] ?? c.entite}</Tag>{c.libelle}</> },
              { title: 'Gardée', dataIndex: 'gardeePar' },
              { title: 'Écartée', dataIndex: 'ecarteeDe' },
              { title: 'Motif', dataIndex: 'motif' },
            ]} />
        )}
      </Card>
    </>
  );
}
