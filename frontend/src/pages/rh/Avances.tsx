import { Col, DatePicker, Form, Input, Radio, Row, Select, Table } from 'antd';
import dayjs from 'dayjs';
import CrudPage from '../../components/CrudPage';
import { JustificatifInput, JustificatifLink } from '../../components/Justificatif';

import Money from '../../components/Money';
import { MoneyInput } from '../../components/fields';
import type { JustificatifRef } from '../../api/types';
import { useOptions } from '../../hooks/useApi';
import { date, moisLabel, sum } from '../../utils/format';
import { COMPTE_TRESO, opts } from '../../utils/labels';

interface Avance {
  id: number;
  employeId: number;
  employeNom: string;
  dateAvance: string;
  montant: number;
  moisRetenue: string;
  payeeVia: 'CAISSE' | 'BANQUE';
  motif?: string;
  justificatif?: JustificatifRef;
}

function AvanceForm() {
  const employes = useOptions('employes');
  return (
    <Row gutter={16}>
      <Col span={24}><Form.Item name="employeId" label="Employé" rules={[{ required: true }]}><Select showSearch optionFilterProp="label" options={employes} /></Form.Item></Col>
      <Col span={8}><Form.Item name="dateAvance" label="Date" rules={[{ required: true }]}><DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} /></Form.Item></Col>
      <Col span={8}><Form.Item name="montant" label="Montant" rules={[{ required: true }]}><MoneyInput /></Form.Item></Col>
      <Col span={8}><Form.Item name="moisRetenue" label="Retenue sur la paie de" rules={[{ required: true }]}><DatePicker picker="month" format="MMMM YYYY" style={{ width: '100%' }} /></Form.Item></Col>
      <Col span={8}><Form.Item name="payeeVia" label="Payée par"><Radio.Group options={opts(COMPTE_TRESO)} optionType="button" /></Form.Item></Col>
      <Col span={16}><Form.Item name="motif" label="Motif"><Input /></Form.Item></Col>
      <Col span={24}><Form.Item name="justificatif" label="Reçu signé par l'employé"><JustificatifInput /></Form.Item></Col>
    </Row>
  );
}

export default function Avances() {
  return (
    <CrudPage<Avance>
      title="Avances sur salaire"
      subtitle="Décaissées par la caisse ou la banque et retenues automatiquement sur le bulletin du mois choisi"
      endpoint="/avances"
      module="tresorerie"
      entityLabel="avance"
      dateFields={['dateAvance']}
      defaults={() => ({ dateAvance: dayjs(), moisRetenue: dayjs(), payeeVia: 'CAISSE' })}
      toForm={(a) => ({ ...a, moisRetenue: dayjs(`${a.moisRetenue}-01`) })}
      toRequest={(v) => ({ ...v, moisRetenue: dayjs(v.moisRetenue).format('YYYY-MM') })}
      searchText={(a) => `${a.employeNom} ${a.motif ?? ''}`}
      form={() => <AvanceForm />}
      columns={[
        { title: 'Date', dataIndex: 'dateAvance', render: date },
        { title: 'Employé', dataIndex: 'employeNom', render: (v) => <strong>{v}</strong> },
        { title: 'Montant', dataIndex: 'montant', align: 'right', render: (v) => <Money value={v} /> },
        { title: 'Retenue sur', dataIndex: 'moisRetenue', render: moisLabel },
        { title: 'Payée par', dataIndex: 'payeeVia', render: (v) => COMPTE_TRESO[v] },
        { title: 'Motif', dataIndex: 'motif' },
        { title: 'Reçu', dataIndex: 'justificatif', align: 'center', render: (j) => <JustificatifLink value={j} /> },
      ]}
      tableSummary={(rows) => (
        <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={2}>Total</Table.Summary.Cell>
          <Table.Summary.Cell index={2} align="right"><Money value={sum([...rows], (r) => r.montant)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={3} colSpan={5} />
        </Table.Summary.Row>
      )}
    />
  );
}
