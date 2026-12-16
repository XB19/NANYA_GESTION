import { Col, DatePicker, Divider, Form, Input, Row, Select, Table } from 'antd';
import dayjs from 'dayjs';
import CrudPage from '../../components/CrudPage';
import Money from '../../components/Money';
import { MoneyInput, TonneInput } from '../../components/fields';
import { useApi, useOptions } from '../../hooks/useApi';
import type { Ref } from '../../api/types';
import { date, fcfa, sum, tonnes } from '../../utils/format';
import type { EnlevementRow } from './Enlevements';

/** Bon de chargement CIMCO : un camion, rattaché au bon d'enlèvement (« Trans. Contact »). */
export interface ChargementRow {
  id: number;
  dateChargement: string;
  numero: string;
  enlevement: Ref;
  commande: Ref;
  camion?: Ref;
  plaqueTete: string;
  plaqueRemorque?: string;
  lieuChargement?: string;
  destination?: string;
  chauffeurNom?: string;
  chauffeurContact?: string;
  numeroPesee?: string;
  dateExpiration?: string;
  quantite: number;
  prixTransportTonne: number;
  montantTransport: number;
  client: string;
}

function ChargementForm({ editing }: { editing: ChargementRow | null }) {
  const form = Form.useFormInstance();
  const camions = useOptions('camions');
  const { data: enlevements } = useApi<EnlevementRow[]>('/ventes/enlevements', { tout: true }, []);
  const camionId = Form.useWatch('camionId');
  const enlevementId = Form.useWatch('enlevementId');
  const qte = Form.useWatch('quantite');
  const prix = Form.useWatch('prixTransportTonne');

  const reste = (e: EnlevementRow) => e.resteACharger + (editing && editing.enlevement.id === e.id ? editing.quantite : 0);
  const choisi = (enlevements ?? []).find((e) => e.id === enlevementId);

  const onCamion = (id?: number) => {
    const c = camions.find((o) => o.value === id);
    if (c) {
      form.setFieldsValue({ plaqueTete: c.raw.plaqueTete, plaqueRemorque: c.raw.plaqueRemorque, chauffeurNom: form.getFieldValue('chauffeurNom') || c.raw.chauffeurAttitre });
    }
  };

  const onEnlevement = (id?: number) => {
    const e = (enlevements ?? []).find((x) => x.id === id);
    if (!e) return;
    form.setFieldsValue({
      quantite: form.getFieldValue('quantite') || reste(e),
      destination: form.getFieldValue('destination') || e.destination || e.region,
      lieuChargement: form.getFieldValue('lieuChargement') || e.lieuChargement,
    });
  };

  return (
    <>
      <Divider orientation="left" orientationMargin={0} style={{ marginTop: 0 }}>Bon de chargement CIMCO</Divider>
      <Row gutter={16}>
        <Col span={8}>
          <Form.Item name="numero" label="N° du bon de chargement" rules={[{ required: true }]}
            tooltip="Numéro imprimé en haut du bon CIMCO, par exemple 4500226953">
            <Input placeholder="4500226953" />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="dateChargement" label="Date" rules={[{ required: true }]}>
            <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="dateExpiration" label="Date d'expiration">
            <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
          </Form.Item>
        </Col>
        <Col span={16}>
          <Form.Item name="enlevementId" label="Trans. Contact (n° du bon d'enlèvement)" rules={[{ required: true }]}>
            <Select showSearch optionFilterProp="label" onChange={onEnlevement}
              options={(enlevements ?? []).filter((e) => reste(e) > 0 || e.id === enlevementId)
                .map((e) => ({ value: e.id, label: `${e.numero} — ${e.client.label}, ${e.destination ?? e.region ?? ''} — reste ${tonnes(reste(e))}` }))} />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="quantite" label="Tonnage chargé"
            tooltip="Vide : le camion charge tout le reste du bon d'enlèvement"
            rules={[{
              validator: (_, v) => !choisi || v == null || v <= reste(choisi) ? Promise.resolve()
                : Promise.reject(new Error(`Reste à charger : ${tonnes(reste(choisi))}`)),
            }]}>
            <TonneInput />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="camionId" label="Camion de la flotte" tooltip="Laisser vide pour un camion externe">
            <Select allowClear showSearch optionFilterProp="label" options={camions} onChange={onCamion} />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="plaqueTete" label="Camion-tracteur" rules={[{ required: !camionId, message: 'Plaque obligatoire' }]}>
            <Input disabled={!!camionId} placeholder="TG 0993 BU" />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="plaqueRemorque" label="Semi-remorque"><Input /></Form.Item>
        </Col>
        <Col span={12}>
          <Form.Item name="lieuChargement" label="Lieu de chargement"><Input /></Form.Item>
        </Col>
        <Col span={12}>
          <Form.Item name="destination" label="Destination"><Input /></Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="chauffeurNom" label="Chauffeur"><Input /></Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="chauffeurContact" label="Chauffeur contact"><Input /></Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="numeroPesee" label="N° pesée départ"><Input /></Form.Item>
        </Col>
      </Row>

      <Divider orientation="left" orientationMargin={0}>Transport facturé à CIMCO</Divider>
      <Row gutter={16}>
        <Col span={12}>
          <Form.Item name="prixTransportTonne" label="Prix de transport par tonne"><MoneyInput /></Form.Item>
        </Col>
        <Col span={12}>
          <Form.Item label="Montant du transport">
            <div className="num" style={{ paddingTop: 5, fontWeight: 600 }}>
              {fcfa((qte ?? (choisi ? reste(choisi) : 0)) * (prix ?? 0))}
            </div>
          </Form.Item>
        </Col>
      </Row>
    </>
  );
}

export default function Chargements() {
  return (
    <CrudPage<ChargementRow>
      title="Bons de chargement"
      subtitle="Bons émis par CIMCO pour chaque camion, après le bon d'enlèvement — base de l'état de transport"
      endpoint="/ventes/chargements"
      module="vente"
      entityLabel="bon de chargement"
      periodic
      modalWidth={820}
      dateFields={['dateChargement', 'dateExpiration']}
      defaults={() => ({ dateChargement: dayjs(), dateExpiration: dayjs(), prixTransportTonne: 6000 })}
      toForm={(c) => ({ ...c, enlevementId: c.enlevement.id, camionId: c.camion?.id })}
      searchText={(c) => `${c.numero} ${c.enlevement.label} ${c.commande.label} ${c.plaqueTete} ${c.destination ?? ''} ${c.chauffeurNom ?? ''} ${c.client}`}
      form={(_, editing) => <ChargementForm editing={editing} />}
      csv={[
        { title: 'Date', value: (r) => date(r.dateChargement) },
        { title: 'N° bon de chargement', value: (r) => r.numero },
        { title: "N° bon d'enlèvement", value: (r) => r.enlevement.label },
        { title: 'Bon de commande', value: (r) => r.commande.label },
        { title: 'Camion-tracteur', value: (r) => r.plaqueTete },
        { title: 'Semi-remorque', value: (r) => r.plaqueRemorque },
        { title: 'Lieu', value: (r) => r.lieuChargement },
        { title: 'Destination', value: (r) => r.destination },
        { title: 'Chauffeur', value: (r) => r.chauffeurNom },
        { title: 'Contact', value: (r) => r.chauffeurContact },
        { title: 'N° pesée', value: (r) => r.numeroPesee },
        { title: 'Tonnage', value: (r) => r.quantite },
        { title: 'Prix transport / t', value: (r) => r.prixTransportTonne },
        { title: 'Montant transport', value: (r) => r.montantTransport },
      ]}
      columns={[
        { title: 'Date', dataIndex: 'dateChargement', render: date },
        { title: 'N° BCH', dataIndex: 'numero', render: (v) => <strong>{v}</strong> },
        { title: 'N° BE', dataIndex: ['enlevement', 'label'] },
        { title: 'Client', dataIndex: 'client' },
        { title: 'Camion (tracteur / remorque)', key: 'pl', render: (_, r) => `${r.plaqueTete}${r.plaqueRemorque ? ' / ' + r.plaqueRemorque : ''}` },
        { title: 'Destination', dataIndex: 'destination' },
        { title: 'Chauffeur', dataIndex: 'chauffeurNom' },
        { title: 'Tonnage', dataIndex: 'quantite', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
        { title: 'Transport / t', dataIndex: 'prixTransportTonne', align: 'right', render: (v) => <Money value={v} /> },
        { title: 'Montant transport', dataIndex: 'montantTransport', align: 'right', render: (v) => <Money value={v} strong /> },
      ]}
      tableSummary={(rows) => (
        <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={7}>Total</Table.Summary.Cell>
          <Table.Summary.Cell index={7} align="right"><span className="num">{tonnes(sum([...rows], (r) => r.quantite))}</span></Table.Summary.Cell>
          <Table.Summary.Cell index={8} />
          <Table.Summary.Cell index={9} align="right"><Money value={sum([...rows], (r) => r.montantTransport)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={10} />
        </Table.Summary.Row>
      )}
    />
  );
}
