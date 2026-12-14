import { Col, DatePicker, Form, Input, Radio, Row, Select, Table, Tag } from 'antd';
import dayjs from 'dayjs';
import CrudPage from '../../components/CrudPage';
import { JustificatifInput, JustificatifLink } from '../../components/Justificatif';

import Money from '../../components/Money';
import { MoneyInput } from '../../components/fields';
import { useOptions } from '../../hooks/useApi';
import type { JustificatifRef, Ref } from '../../api/types';
import { date, sum } from '../../utils/format';
import { CATEGORIE_DEPENSE, COMPTE_TRESO, opts } from '../../utils/labels';

interface Depense {
  id: number;
  dateDepense: string;
  camion?: Ref;
  categorie: string;
  libelle?: string;
  montant: number;
  fournisseur?: string;
  reference?: string;
  payeVia: 'CAISSE' | 'BANQUE';
  justificatif?: JustificatifRef;
}

function DepenseForm() {
  const camions = useOptions('camions');
  return (
    <Row gutter={16}>
      <Col span={8}>
        <Form.Item name="dateDepense" label="Date" rules={[{ required: true }]}>
          <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
        </Form.Item>
      </Col>
      <Col span={16}>
        <Form.Item name="camionId" label="Camion" tooltip="Laisser vide pour une dépense générale du parc">
          <Select allowClear showSearch optionFilterProp="label" options={camions} placeholder="Tout le parc" />
        </Form.Item>
      </Col>
      <Col span={12}>
        <Form.Item name="categorie" label="Rubrique" rules={[{ required: true }]}>
          <Select options={opts(CATEGORIE_DEPENSE)} />
        </Form.Item>
      </Col>
      <Col span={12}>
        <Form.Item name="montant" label="Montant" rules={[{ required: true }]}><MoneyInput /></Form.Item>
      </Col>
      <Col span={24}>
        <Form.Item name="libelle" label="Libellé"><Input /></Form.Item>
      </Col>
      <Col span={12}>
        <Form.Item name="fournisseur" label="Fournisseur / garage"><Input /></Form.Item>
      </Col>
      <Col span={12}>
        <Form.Item name="reference" label="N° facture / reçu"><Input /></Form.Item>
      </Col>
      <Col span={24}>
        <Form.Item name="payeVia" label="Payé par">
          <Radio.Group options={opts(COMPTE_TRESO)} optionType="button" />
        </Form.Item>
      </Col>
      <Col span={24}>
        <Form.Item name="justificatif" label="Reçu / facture"><JustificatifInput /></Form.Item>
      </Col>
    </Row>
  );
}

export default function DepensesCamion() {
  return (
    <CrudPage<Depense>
      title="Autres dépenses mensuelles"
      subtitle="Vidange, maintenance, pièces de rechange, salaires hors paie... par camion"
      endpoint="/transport/depenses"
      module="transport"
      entityLabel="dépense"
      periodic
      dateFields={['dateDepense']}
      defaults={() => ({ dateDepense: dayjs(), categorie: 'VIDANGE', payeVia: 'CAISSE' })}
      toForm={(d) => ({ ...d, camionId: d.camion?.id })}
      searchText={(d) => `${d.camion?.label ?? ''} ${d.libelle ?? ''} ${d.fournisseur ?? ''} ${CATEGORIE_DEPENSE[d.categorie]}`}
      form={() => <DepenseForm />}
      csv={[
        { title: 'Date', value: (r) => date(r.dateDepense) },
        { title: 'Camion', value: (r) => r.camion?.label ?? 'Parc' },
        { title: 'Rubrique', value: (r) => CATEGORIE_DEPENSE[r.categorie] },
        { title: 'Libellé', value: (r) => r.libelle },
        { title: 'Fournisseur', value: (r) => r.fournisseur },
        { title: 'Montant', value: (r) => r.montant },
      ]}
      columns={[
        { title: 'Date', dataIndex: 'dateDepense', render: date },
        { title: 'Camion', dataIndex: ['camion', 'label'], render: (v) => v ?? <Tag>Tout le parc</Tag> },
        {
          title: 'Rubrique', dataIndex: 'categorie', render: (c) => <Tag color="blue">{CATEGORIE_DEPENSE[c]}</Tag>,
          filters: Object.entries(CATEGORIE_DEPENSE).map(([value, text]) => ({ value, text })),
          onFilter: (v, r) => r.categorie === v,
        },
        { title: 'Libellé', dataIndex: 'libelle' },
        { title: 'Fournisseur', dataIndex: 'fournisseur' },
        { title: 'Réf.', dataIndex: 'reference' },
        { title: 'Payé par', dataIndex: 'payeVia', render: (v) => COMPTE_TRESO[v] },
        { title: 'Montant', dataIndex: 'montant', align: 'right', render: (v) => <Money value={v} /> },
        { title: 'Reçu', dataIndex: 'justificatif', align: 'center', render: (j) => <JustificatifLink value={j} /> },
      ]}
      tableSummary={(rows) => (
        <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={7}>Total</Table.Summary.Cell>
          <Table.Summary.Cell index={7} align="right"><Money value={sum([...rows], (r) => r.montant)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={8} colSpan={2} />
        </Table.Summary.Row>
      )}
    />
  );
}
