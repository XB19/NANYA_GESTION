import { useState } from 'react';
import { App, Button, Card, Col, DatePicker, Form, Input, Modal, Popconfirm, Radio, Row, Segmented, Select, Space, Table, Tag, Tooltip } from 'antd';
import { DeleteOutlined, DownloadOutlined, EditOutlined, LockOutlined, MinusCircleOutlined, PlusCircleOutlined } from '@ant-design/icons';
import dayjs from 'dayjs';
import PageHeader from '../../components/PageHeader';
import MonthFilter, { currentMonth } from '../../components/MonthFilter';
import StatCard from '../../components/StatCard';
import Money from '../../components/Money';
import { MoneyInput } from '../../components/fields';
import { JustificatifInput, JustificatifLink } from '../../components/Justificatif';
import type { JustificatifRef } from '../../api/types';
import { useApi, useOptions } from '../../hooks/useApi';
import { api, errorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import { date, fcfa, moisLabel } from '../../utils/format';
import { COMPTE_TRESO, opts, sourceLabel } from '../../utils/labels';
import { exportCsv } from '../../utils/exportCsv';

interface Mouvement {
  id: number;
  dateMouvement: string;
  compte: 'CAISSE' | 'BANQUE';
  sens: 'ENTREE' | 'SORTIE';
  montant: number;
  libelle: string;
  compteContrepartie: string;
  compteContrepartieLibelle?: string;
  tiers?: string;
  reference?: string;
  source: string;
  soldeApres: number;
  justificatif?: JustificatifRef;
  createdBy?: string;
}

interface Journal {
  soldeInitial: number;
  totalEntrees: number;
  totalSorties: number;
  soldeFinal: number;
  mouvements: Mouvement[];
}

export default function Tresorerie() {
  const { message } = App.useApp();
  const { can } = useAuth();
  const writable = can('tresorerie');
  const comptes = useOptions('comptes');
  const [compte, setCompte] = useState<'CAISSE' | 'BANQUE'>('CAISSE');
  const [mois, setMois] = useState(currentMonth());
  const { data: j, loading, reload } = useApi<Journal>('/tresorerie/journal', { compte, mois });
  const { data: soldes, reload: reloadSoldes } = useApi<{ caisse: number; banque: number; total: number }>('/tresorerie/soldes');
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<Mouvement | null>(null);
  const [form] = Form.useForm();

  const ouvrir = (m: Mouvement | null, sens?: 'ENTREE' | 'SORTIE') => {
    setEditing(m);
    form.resetFields();
    form.setFieldsValue(m ? { ...m, dateMouvement: dayjs(m.dateMouvement) } : { dateMouvement: dayjs(), compte, sens });
    setOpen(true);
  };

  const enregistrer = async () => {
    const v = await form.validateFields();
    const body = { ...v, dateMouvement: v.dateMouvement.format('YYYY-MM-DD') };
    try {
      if (editing) await api.put(`/tresorerie/mouvements/${editing.id}`, body);
      else await api.post('/tresorerie/mouvements', body);
      message.success('Mouvement enregistré et comptabilisé');
      setOpen(false);
      reload();
      reloadSoldes();
    } catch (e) {
      message.error(errorMessage(e));
    }
  };

  const supprimer = async (m: Mouvement) => {
    try {
      await api.delete(`/tresorerie/mouvements/${m.id}`);
      message.success('Mouvement supprimé');
      reload();
      reloadSoldes();
    } catch (e) {
      message.error(errorMessage(e));
    }
  };

  const sens = Form.useWatch('sens', form);

  return (
    <>
      <PageHeader
        title="Trésorerie"
        subtitle="Journal de caisse et de banque — chaque mouvement est comptabilisé automatiquement"
        extra={<>
          <MonthFilter value={mois} onChange={setMois} />
          <Button icon={<DownloadOutlined />} onClick={() => j && exportCsv(`${compte.toLowerCase()}-${mois}`, [
            { title: 'Date', value: (r: Mouvement) => date(r.dateMouvement) },
            { title: 'Libellé', value: (r) => r.libelle },
            { title: 'Tiers', value: (r) => r.tiers },
            { title: 'Référence', value: (r) => r.reference },
            { title: 'Compte', value: (r) => r.compteContrepartie },
            { title: 'Entrée', value: (r) => (r.sens === 'ENTREE' ? r.montant : null) },
            { title: 'Sortie', value: (r) => (r.sens === 'SORTIE' ? r.montant : null) },
            { title: 'Solde', value: (r) => r.soldeApres },
          ], j.mouvements)}>Exporter</Button>
          {writable && <>
            <Button icon={<PlusCircleOutlined />} onClick={() => ouvrir(null, 'ENTREE')}>Encaissement</Button>
            <Button type="primary" icon={<MinusCircleOutlined />} onClick={() => ouvrir(null, 'SORTIE')}>Décaissement</Button>
          </>}
        </>}
      />

      <Row gutter={[16, 16]}>
        <Col xs={24} md={8}><StatCard label="Solde caisse (aujourd'hui)" color="#2e9a7e" value={fcfa(soldes?.caisse)} valueClass={soldes && soldes.caisse < 0 ? 'neg' : ''} /></Col>
        <Col xs={24} md={8}><StatCard label="Solde banque (aujourd'hui)" value={fcfa(soldes?.banque)} valueClass={soldes && soldes.banque < 0 ? 'neg' : ''} /></Col>
        <Col xs={24} md={8}><StatCard label="Trésorerie totale" color="#2e9a7e" value={fcfa(soldes?.total)} /></Col>
      </Row>

      <Card bordered={false} style={{ marginTop: 16 }}
        title={<Segmented value={compte} onChange={(v) => setCompte(v as 'CAISSE' | 'BANQUE')} options={[{ value: 'CAISSE', label: 'Caisse' }, { value: 'BANQUE', label: 'Banque' }]} />}
        extra={j && (
          <Space size="large" wrap>
            <span>Solde au début de {moisLabel(mois)} : <Money value={j.soldeInitial} strong /></span>
            <span className="pos">Entrées : <span className="num">{fcfa(j.totalEntrees)}</span></span>
            <span className="neg">Sorties : <span className="num">{fcfa(j.totalSorties)}</span></span>
            <span>Solde fin : <Money value={j.soldeFinal} strong signed /></span>
          </Space>
        )}>
        <Table<Mouvement> rowKey="id" size="middle" loading={loading} dataSource={j?.mouvements ?? []}
          pagination={{ pageSize: 25 }} scroll={{ x: 'max-content' }}
          columns={[
            { title: 'Date', dataIndex: 'dateMouvement', render: date },
            { title: 'Libellé', dataIndex: 'libelle' },
            { title: 'Tiers', dataIndex: 'tiers' },
            { title: 'Réf.', dataIndex: 'reference' },
            { title: 'Imputation', dataIndex: 'compteContrepartie', render: (c, r) => <Tooltip title={r.compteContrepartieLibelle}><Tag>{c}</Tag></Tooltip> },
            { title: 'Origine', dataIndex: 'source', render: (s) => s === 'MANUEL' ? <Tag color="blue">Saisie</Tag> : <Tag icon={<LockOutlined />}>{sourceLabel(s)}</Tag> },
            { title: 'Entrée', key: 'in', align: 'right', render: (_, r) => r.sens === 'ENTREE' ? <span className="num pos">{fcfa(r.montant)}</span> : '' },
            { title: 'Sortie', key: 'out', align: 'right', render: (_, r) => r.sens === 'SORTIE' ? <span className="num neg">{fcfa(r.montant)}</span> : '' },
            { title: 'Solde', dataIndex: 'soldeApres', align: 'right', render: (v) => <Money value={v} strong /> },
            { title: 'Pièce', dataIndex: 'justificatif', align: 'center', render: (jf) => <JustificatifLink value={jf} /> },
            {
              title: '', key: 'a', align: 'right',
              render: (_, r) => writable && r.source === 'MANUEL' && (
                <Space size={2}>
                  <Button type="text" icon={<EditOutlined />} onClick={() => ouvrir(r)} />
                  <Popconfirm title="Supprimer ce mouvement et son écriture ?" okText="Supprimer" cancelText="Annuler" okButtonProps={{ danger: true }} onConfirm={() => supprimer(r)}>
                    <Button type="text" danger icon={<DeleteOutlined />} />
                  </Popconfirm>
                </Space>
              ),
            },
          ]} />
      </Card>

      <Modal open={open} onCancel={() => setOpen(false)} onOk={enregistrer} okText="Enregistrer" cancelText="Annuler" destroyOnClose
        title={editing ? 'Modifier le mouvement' : sens === 'ENTREE' ? 'Nouvel encaissement' : 'Nouveau décaissement'} width={620}>
        <Form form={form} layout="vertical" style={{ marginTop: 12 }}>
          <Row gutter={16}>
            <Col span={8}><Form.Item name="dateMouvement" label="Date" rules={[{ required: true }]}><DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} /></Form.Item></Col>
            <Col span={8}><Form.Item name="compte" label="Compte" rules={[{ required: true }]}><Radio.Group options={opts(COMPTE_TRESO)} optionType="button" /></Form.Item></Col>
            <Col span={8}><Form.Item name="sens" label="Sens" rules={[{ required: true }]}><Radio.Group options={[{ value: 'ENTREE', label: 'Entrée' }, { value: 'SORTIE', label: 'Sortie' }]} optionType="button" /></Form.Item></Col>
            <Col span={24}><Form.Item name="libelle" label="Libellé" rules={[{ required: true }]}><Input /></Form.Item></Col>
            <Col span={12}><Form.Item name="montant" label="Montant" rules={[{ required: true }]}><MoneyInput /></Form.Item></Col>
            <Col span={12}>
              <Form.Item name="compteContrepartie" label="Imputation comptable" rules={[{ required: true }]}
                tooltip="Ex. 411 règlement client, 6053 carburant, 585 virement interne">
                <Select showSearch optionFilterProp="label" options={comptes.filter((c) => !['571', '521'].includes(c.value as string))} />
              </Form.Item>
            </Col>
            <Col span={12}><Form.Item name="tiers" label="Tiers"><Input /></Form.Item></Col>
            <Col span={12}><Form.Item name="reference" label="Référence / pièce"><Input /></Form.Item></Col>
            <Col span={24}><Form.Item name="justificatif" label="Reçu / pièce justificative"><JustificatifInput /></Form.Item></Col>
          </Row>
        </Form>
      </Modal>
    </>
  );
}
