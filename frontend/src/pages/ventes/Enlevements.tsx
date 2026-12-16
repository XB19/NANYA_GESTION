import { Alert, Col, DatePicker, Divider, Form, Input, Progress, Row, Select, Table } from 'antd';
import dayjs from 'dayjs';
import TamponAlerte from '../../components/TamponAlerte';
import TiersSelect, { tiersRequest } from '../../components/TiersSelect';
import CrudPage from '../../components/CrudPage';
import Money from '../../components/Money';
import { MoneyInput, TonneInput } from '../../components/fields';
import { useApi, useOptions } from '../../hooks/useApi';
import type { Ref } from '../../api/types';
import { date, fcfa, sum, tonnes } from '../../utils/format';
import type { CommandeRow } from './Commandes';

/** Bon d'enlèvement CIMCO (suit le bon de commande NANYA) + vente au client de NANYA. */
export interface EnlevementRow {
  id: number;
  dateEnlevement: string;
  numero: string;
  commande: Ref;
  designation?: string;
  typeSac?: string;
  quantite: number;
  region?: string;
  destination?: string;
  lieuChargement?: string;
  client: Ref;
  prixLivre: number;
  montant: number;
  quantiteChargee: number;
  resteACharger: number;
  nombreChargements: number;
  montantTransport: number;
}

const REGIONS = ['Maritime', 'Plateaux', 'Centrale', 'Kara', 'Savanes'];

function EnlevementForm() {
  const form = Form.useFormInstance();
  const clients = useOptions('clients');
  const { data: commandes } = useApi<CommandeRow[]>('/ventes/commandes', { tout: true }, []);
  const q = Form.useWatch('quantite');
  const p = Form.useWatch('prixLivre');
  const dateE = Form.useWatch('dateEnlevement');
  const region = Form.useWatch('region');
  const commandeId = Form.useWatch('commandeId');
  const jour = dateE ? dayjs(dateE).format('YYYY-MM-DD') : undefined;
  const { data: std } = useApi<{ prixTonne: number | null }>('/ventes/prix-standard-applicable', { date: jour, region: region || undefined });
  const standard = std?.prixTonne ?? null;
  const ecart = standard != null && p ? (p - standard) * (q ?? 0) : null;

  return (
    <>
      <Divider orientation="left" orientationMargin={0} style={{ marginTop: 0 }}>Bon d'enlèvement CIMCO</Divider>
      <Row gutter={16}>
        <Col span={8}>
          <Form.Item name="numero" label="N° du bon d'enlèvement" rules={[{ required: true }]}
            tooltip="Numéro imprimé en haut du bon CIMCO, par exemple 2500051944">
            <Input placeholder="2500051944" />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="dateEnlevement" label="Date" rules={[{ required: true }]}>
            <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="commandeId" label="BC / RGLT client (bon de commande)" rules={[{ required: true }]}>
            <Select showSearch optionFilterProp="label"
              options={(commandes ?? []).filter((c) => c.resteAEnlever > 0 || c.id === commandeId)
                .map((c) => ({ value: c.id, label: `${c.numero} — reste ${tonnes(c.resteAEnlever)}` }))} />
          </Form.Item>
        </Col>
        <Col span={12}>
          <Form.Item name="designation" label="Désignation">
            <Input placeholder="CPJ 45 SAC 50 KG KRAFT" />
          </Form.Item>
        </Col>
        <Col span={6}>
          <Form.Item name="typeSac" label="Type de sac">
            <Select allowClear options={['Kraft', 'Papier', 'Polypropylène', 'Vrac'].map((v) => ({ value: v, label: v }))} />
          </Form.Item>
        </Col>
        <Col span={6}>
          <Form.Item name="quantite" label="Tonnage" rules={[{ required: true }]}><TonneInput /></Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="region" label="Région">
            <Select allowClear showSearch options={REGIONS.map((v) => ({ value: v, label: v }))} />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="destination" label="Destination"><Input placeholder="Région des Savanes, Dapaong..." /></Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="lieuChargement" label="Lieu de chargement"><Input /></Form.Item>
        </Col>
      </Row>

      <Divider orientation="left" orientationMargin={0}>Vente au client NANYA</Divider>
      <Row gutter={16}>
        <Col span={10}>
          <Form.Item name="clientId" label="Client déchargé à la destination" rules={[{ required: true }]}>
            <TiersSelect allowClear={false} options={clients}
              onChange={(id) => {
                const c = clients.find((o) => o.value === id);
                if (c?.raw.region && !form.getFieldValue('region')) form.setFieldValue('region', c.raw.region);
              }} />
          </Form.Item>
        </Col>
        <Col span={7}>
          <Form.Item name="prixLivre" label="Prix livré (par tonne)" rules={[{ required: true }]}><MoneyInput /></Form.Item>
        </Col>
        <Col span={7}>
          <Form.Item label="Montant de la vente">
            <div className="num" style={{ paddingTop: 5, fontWeight: 600 }}>{fcfa((q ?? 0) * (p ?? 0))}</div>
          </Form.Item>
        </Col>
        <Col span={24}>
          {standard == null ? (
            <Alert type="warning" showIcon message="Aucun prix standard en vigueur à cette date : cette vente ne sera pas comptée dans le solde tampon."
              description="Renseignez le prix fixé par l'État dans Vente de marchandises > Prix standard (État)." />
          ) : (
            <Alert showIcon type={ecart == null || ecart === 0 ? 'info' : ecart > 0 ? 'success' : 'warning'}
              message={<>Prix standard : <strong>{fcfa(standard)} / t</strong>
                {ecart != null && ecart !== 0 && <> — {ecart > 0 ? 'surplus mis au tampon' : 'remise prise sur le tampon'} : <strong>{fcfa(Math.abs(ecart))}</strong></>}
                {ecart === 0 && <> — vendu au prix standard</>}</>} />
          )}
        </Col>
      </Row>
    </>
  );
}

export default function Enlevements() {
  return (
    <CrudPage<EnlevementRow>
      title="Bons d'enlèvement"
      subtitle="Bons émis par CIMCO après le bon de commande — chaque bon enregistre aussi la vente au client (411 / 701)"
      endpoint="/ventes/enlevements"
      module="vente"
      entityLabel="bon d'enlèvement"
      periodic
      modalWidth={820}
      dateFields={['dateEnlevement']}
      defaults={() => ({ dateEnlevement: dayjs(), typeSac: 'Kraft', designation: 'CPJ 45 SAC 50 KG KRAFT', lieuChargement: 'LOME' })}
      toForm={(e) => ({ ...e, commandeId: e.commande.id, clientId: e.client.id })}
      toRequest={(v) => tiersRequest(v, 'clientId', 'clientNom')}
      summary={() => <TamponAlerte />}
      searchText={(e) => `${e.numero} ${e.client.label} ${e.region ?? ''} ${e.destination ?? ''} ${e.commande.label}`}
      form={() => <EnlevementForm />}
      csv={[
        { title: 'Date', value: (r) => date(r.dateEnlevement) },
        { title: 'N° bon d\'enlèvement', value: (r) => r.numero },
        { title: 'Bon de commande', value: (r) => r.commande.label },
        { title: 'Désignation', value: (r) => r.designation },
        { title: 'Type de sac', value: (r) => r.typeSac },
        { title: 'Tonnage', value: (r) => r.quantite },
        { title: 'Région', value: (r) => r.region },
        { title: 'Destination', value: (r) => r.destination },
        { title: 'Client', value: (r) => r.client.label },
        { title: 'Prix livré', value: (r) => r.prixLivre },
        { title: 'Montant', value: (r) => r.montant },
        { title: 'Chargé', value: (r) => r.quantiteChargee },
        { title: 'Transport', value: (r) => r.montantTransport },
      ]}
      columns={[
        { title: 'Date', dataIndex: 'dateEnlevement', render: date },
        { title: 'N° BE', dataIndex: 'numero', render: (v) => <strong>{v}</strong> },
        { title: 'Commande', dataIndex: ['commande', 'label'] },
        { title: 'Désignation', dataIndex: 'designation', render: (v, r) => v ?? r.typeSac },
        { title: 'Région', dataIndex: 'region' },
        { title: 'Destination', dataIndex: 'destination' },
        { title: 'Client', dataIndex: ['client', 'label'] },
        { title: 'Tonnage', dataIndex: 'quantite', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
        { title: 'Prix livré', dataIndex: 'prixLivre', align: 'right', render: (v) => <Money value={v} /> },
        { title: 'Montant', dataIndex: 'montant', align: 'right', render: (v) => <Money value={v} strong /> },
        {
          title: 'Chargement', key: 'chg', width: 170,
          render: (_, r) => (
            <div>
              <Progress percent={Math.round((r.quantiteChargee / r.quantite) * 100)} size="small"
                status={r.resteACharger <= 0 ? 'success' : 'active'} />
              <small style={{ color: '#64748b' }}>
                {r.nombreChargements} camion(s){r.resteACharger > 0 ? ` · reste ${tonnes(r.resteACharger)}` : ''}
              </small>
            </div>
          ),
        },
      ]}
      tableSummary={(rows) => (
        <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={7}>Total</Table.Summary.Cell>
          <Table.Summary.Cell index={7} align="right"><span className="num">{tonnes(sum([...rows], (r) => r.quantite))}</span></Table.Summary.Cell>
          <Table.Summary.Cell index={8} />
          <Table.Summary.Cell index={9} align="right"><Money value={sum([...rows], (r) => r.montant)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={10} />
          <Table.Summary.Cell index={11} />
        </Table.Summary.Row>
      )}
    />
  );
}
