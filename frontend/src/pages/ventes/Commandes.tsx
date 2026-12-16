import { Col, DatePicker, Form, Input, Progress, Row, Select, Table } from 'antd';
import dayjs from 'dayjs';
import CrudPage from '../../components/CrudPage';
import Money from '../../components/Money';
import { MoneyInput, TonneInput } from '../../components/fields';
import { useApi } from '../../hooks/useApi';
import type { Ref } from '../../api/types';
import { date, fcfa, sum, tonnes } from '../../utils/format';
import type { VersementRow } from './Versements';

export interface CommandeRow {
  id: number;
  dateCommande: string;
  numero: string;
  versement?: Ref;
  produit?: string;
  quantite: number;
  montant: number;
  prixUnitaire: number;
  quantiteEnlevee: number;
  resteAEnlever: number;
  observations?: string;
}

function CommandeForm({ editing }: { editing: CommandeRow | null }) {
  const { data: versements } = useApi<VersementRow[]>('/ventes/versements', { tout: true }, []);
  const qte = Form.useWatch('quantite');
  const montant = Form.useWatch('montant');
  const dateCmd = Form.useWatch('dateCommande');
  const jour = dateCmd ? dayjs(dateCmd).format('YYYY-MM-DD') : undefined;
  const { data: prochain } = useApi<{ numero: string }>(
    editing ? null : '/ventes/commandes/prochain-numero', { date: jour });
  return (
    <Row gutter={16}>
      <Col span={8}>
        <Form.Item name="dateCommande" label="Date du bon de commande" rules={[{ required: true }]}>
          <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
        </Form.Item>
      </Col>
      <Col span={8}>
        <Form.Item label="Numéro du bon de commande" tooltip="Attribué automatiquement à l'enregistrement">
          <Input disabled value={editing ? editing.numero : (prochain?.numero ?? '…')}
            addonAfter={editing ? undefined : 'auto'} />
        </Form.Item>
      </Col>
      <Col span={8}>
        <Form.Item name="versementId" label="Versement associé">
          <Select allowClear showSearch optionFilterProp="label"
            options={(versements ?? []).map((v) => ({ value: v.id, label: `${v.reference} — ${fcfa(v.solde)} dispo.` }))} />
        </Form.Item>
      </Col>
      <Col span={24}>
        <Form.Item name="produit" label="Produit"><Input placeholder="Ciment CPJ 42.5..." /></Form.Item>
      </Col>
      <Col span={8}>
        <Form.Item name="quantite" label="Quantité commandée" rules={[{ required: true }]}><TonneInput /></Form.Item>
      </Col>
      <Col span={10}>
        <Form.Item name="montant" label="Montant de la commande" rules={[{ required: true }]}><MoneyInput /></Form.Item>
      </Col>
      <Col span={6}>
        <Form.Item label="Prix unitaire">
          <div className="num" style={{ paddingTop: 5 }}>{qte && montant ? `${fcfa(montant / qte)} / t` : '—'}</div>
        </Form.Item>
      </Col>
      <Col span={24}>
        <Form.Item name="observations" label="Observations"><Input.TextArea rows={2} /></Form.Item>
      </Col>
    </Row>
  );
}

export default function Commandes() {
  return (
    <CrudPage<CommandeRow>
      title="Bons de commande"
      subtitle="Commandes passées à l'usine et suivi des quantités enlevées"
      endpoint="/ventes/commandes"
      module="vente"
      entityLabel="bon de commande"
      periodic
      dateFields={['dateCommande']}
      defaults={() => ({ dateCommande: dayjs() })}
      toForm={(c) => ({ ...c, versementId: c.versement?.id })}
      searchText={(c) => `${c.numero} ${c.produit ?? ''} ${c.versement?.label ?? ''}`}
      form={(_, editing) => <CommandeForm editing={editing} />}
      csv={[
        { title: 'Date', value: (r) => date(r.dateCommande) },
        { title: 'Numéro', value: (r) => r.numero },
        { title: 'Versement', value: (r) => r.versement?.label },
        { title: 'Produit', value: (r) => r.produit },
        { title: 'Quantité', value: (r) => r.quantite },
        { title: 'Montant', value: (r) => r.montant },
        { title: 'Enlevé', value: (r) => r.quantiteEnlevee },
        { title: 'Reste', value: (r) => r.resteAEnlever },
      ]}
      columns={[
        { title: 'Date', dataIndex: 'dateCommande', render: date },
        { title: 'Numéro', dataIndex: 'numero', render: (v) => <strong>{v}</strong> },
        { title: 'Versement', dataIndex: ['versement', 'label'], render: (v) => v ?? '—' },
        { title: 'Produit', dataIndex: 'produit' },
        { title: 'Quantité', dataIndex: 'quantite', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
        { title: 'Prix unitaire', dataIndex: 'prixUnitaire', align: 'right', render: (v) => <Money value={v} /> },
        { title: 'Montant', dataIndex: 'montant', align: 'right', render: (v) => <Money value={v} strong /> },
        {
          title: 'Enlèvement', key: 'enl', width: 200,
          render: (_, r) => (
            <div>
              <Progress percent={Math.round((r.quantiteEnlevee / r.quantite) * 100)} size="small"
                status={r.resteAEnlever <= 0 ? 'success' : 'active'} />
              <small style={{ color: '#64748b' }}>Reste : {tonnes(r.resteAEnlever)}</small>
            </div>
          ),
        },
      ]}
      tableSummary={(rows) => (
        <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={4}>Total</Table.Summary.Cell>
          <Table.Summary.Cell index={4} align="right"><span className="num">{tonnes(sum([...rows], (r) => r.quantite))}</span></Table.Summary.Cell>
          <Table.Summary.Cell index={5} />
          <Table.Summary.Cell index={6} align="right"><Money value={sum([...rows], (r) => r.montant)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={7} colSpan={2} />
        </Table.Summary.Row>
      )}
    />
  );
}
