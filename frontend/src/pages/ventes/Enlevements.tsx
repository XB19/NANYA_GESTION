import { Alert, Col, DatePicker, Form, Input, Row, Select, Table } from 'antd';
import TamponAlerte from '../../components/TamponAlerte';
import TiersSelect, { tiersRequest } from '../../components/TiersSelect';
import dayjs from 'dayjs';
import CrudPage from '../../components/CrudPage';
import Money from '../../components/Money';
import { MoneyInput, TonneInput } from '../../components/fields';
import { useApi, useOptions } from '../../hooks/useApi';
import type { Ref } from '../../api/types';
import { date, fcfa, sum, tonnes } from '../../utils/format';
import type { ChargementRow } from './Chargements';

interface EnlevementRow {
  id: number;
  dateEnlevement: string;
  numero: string;
  chargement: Ref;
  commande: Ref;
  quantite: number;
  client: Ref;
  region?: string;
  typeSac?: string;
  prixLivre: number;
  montant: number;
  montantTransport: number;
  plaqueTete: string;
  destination?: string;
}

function EnlevementForm() {
  const form = Form.useFormInstance();
  const clients = useOptions('clients');
  const { data: chargements } = useApi<ChargementRow[]>('/ventes/chargements', { tout: true }, []);
  const q = Form.useWatch('quantite');
  const p = Form.useWatch('prixLivre');
  const dateE = Form.useWatch('dateEnlevement');
  const region = Form.useWatch('region');
  const jour = dateE ? dayjs(dateE).format('YYYY-MM-DD') : undefined;
  const { data: std } = useApi<{ prixTonne: number | null }>('/ventes/prix-standard-applicable', { date: jour, region: region || undefined });
  const standard = std?.prixTonne ?? null;
  const ecart = standard != null && p ? (p - standard) * (q ?? 0) : null;

  return (
    <Row gutter={16}>
      <Col span={8}>
        <Form.Item name="dateEnlevement" label="Date du bon d'enlèvement" rules={[{ required: true }]}>
          <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
        </Form.Item>
      </Col>
      <Col span={8}>
        <Form.Item name="numero" label="Numéro du bon d'enlèvement" rules={[{ required: true }]}><Input /></Form.Item>
      </Col>
      <Col span={8}>
        <Form.Item name="chargementId" label="Bon de chargement" rules={[{ required: true }]}>
          <Select showSearch optionFilterProp="label"
            options={(chargements ?? []).map((c) => ({ value: c.id, label: `${c.numero} — ${c.plaqueTete} (${c.commande.label})` }))} />
        </Form.Item>
      </Col>
      <Col span={12}>
        <Form.Item name="clientId" label="Client déchargé à la destination" rules={[{ required: true }]}>
          <TiersSelect allowClear={false} options={clients}
            onChange={(id) => {
              const c = clients.find((o) => o.value === id);
              if (c?.raw.region && !form.getFieldValue('region')) form.setFieldValue('region', c.raw.region);
            }} />
        </Form.Item>
      </Col>
      <Col span={6}>
        <Form.Item name="region" label="Région"><Input /></Form.Item>
      </Col>
      <Col span={6}>
        <Form.Item name="typeSac" label="Type de sac"><Select options={['50 kg', '25 kg', 'Vrac', 'Big bag'].map((v) => ({ value: v, label: v }))} /></Form.Item>
      </Col>
      <Col span={8}>
        <Form.Item name="quantite" label="Quantité à enlever" rules={[{ required: true }]}><TonneInput /></Form.Item>
      </Col>
      <Col span={8}>
        <Form.Item name="prixLivre" label="Prix livré (par tonne)" rules={[{ required: true }]}><MoneyInput /></Form.Item>
      </Col>
      <Col span={8}>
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
  );
}

export default function Enlevements() {
  return (
    <CrudPage<EnlevementRow>
      title="Bons d'enlèvement"
      subtitle="Livraisons aux clients — chaque bon génère l'écriture de vente (411 / 701)"
      endpoint="/ventes/enlevements"
      module="vente"
      entityLabel="bon d'enlèvement"
      periodic
      modalWidth={720}
      dateFields={['dateEnlevement']}
      defaults={() => ({ dateEnlevement: dayjs(), typeSac: '50 kg' })}
      toForm={(e) => ({ ...e, chargementId: e.chargement.id, clientId: e.client.id })}
      toRequest={(v) => tiersRequest(v, 'clientId', 'clientNom')}
      summary={() => <TamponAlerte />}
      searchText={(e) => `${e.numero} ${e.client.label} ${e.region ?? ''} ${e.plaqueTete} ${e.commande.label}`}
      form={() => <EnlevementForm />}
      csv={[
        { title: 'Date', value: (r) => date(r.dateEnlevement) },
        { title: 'Numéro', value: (r) => r.numero },
        { title: 'Chargement', value: (r) => r.chargement.label },
        { title: 'Commande', value: (r) => r.commande.label },
        { title: 'Client', value: (r) => r.client.label },
        { title: 'Région', value: (r) => r.region },
        { title: 'Type de sac', value: (r) => r.typeSac },
        { title: 'Quantité', value: (r) => r.quantite },
        { title: 'Prix livré', value: (r) => r.prixLivre },
        { title: 'Montant', value: (r) => r.montant },
        { title: 'Transport', value: (r) => r.montantTransport },
      ]}
      columns={[
        { title: 'Date', dataIndex: 'dateEnlevement', render: date },
        { title: 'Numéro', dataIndex: 'numero', render: (v) => <strong>{v}</strong> },
        { title: 'Chargement', dataIndex: ['chargement', 'label'] },
        { title: 'Plaque', dataIndex: 'plaqueTete' },
        { title: 'Client', dataIndex: ['client', 'label'] },
        { title: 'Région', dataIndex: 'region' },
        { title: 'Sac', dataIndex: 'typeSac' },
        { title: 'Quantité', dataIndex: 'quantite', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
        { title: 'Prix livré', dataIndex: 'prixLivre', align: 'right', render: (v) => <Money value={v} /> },
        { title: 'Montant', dataIndex: 'montant', align: 'right', render: (v) => <Money value={v} strong /> },
        { title: 'Transport', dataIndex: 'montantTransport', align: 'right', render: (v) => <Money value={v} /> },
      ]}
      tableSummary={(rows) => (
        <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={7}>Total</Table.Summary.Cell>
          <Table.Summary.Cell index={7} align="right"><span className="num">{tonnes(sum([...rows], (r) => r.quantite))}</span></Table.Summary.Cell>
          <Table.Summary.Cell index={8} />
          <Table.Summary.Cell index={9} align="right"><Money value={sum([...rows], (r) => r.montant)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={10} align="right"><Money value={sum([...rows], (r) => r.montantTransport)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={11} />
        </Table.Summary.Row>
      )}
    />
  );
}
