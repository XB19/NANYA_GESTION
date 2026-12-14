import { Col, DatePicker, Form, Input, Row, Select, Table } from 'antd';
import dayjs from 'dayjs';
import CrudPage from '../../components/CrudPage';
import { JustificatifInput, JustificatifLink } from '../../components/Justificatif';

import Money from '../../components/Money';
import { MoneyInput } from '../../components/fields';
import { useApi, useOptions } from '../../hooks/useApi';
import type { JustificatifRef, Ref, Voyage } from '../../api/types';
import { date, sum } from '../../utils/format';

interface Incident {
  id: number;
  dateIncident: string;
  camion: Ref;
  voyage?: Ref;
  lieu?: string;
  motif: string;
  description?: string;
  depenses: number;
  justificatif?: JustificatifRef;
  createdBy?: string;
}

function IncidentForm() {
  const camions = useOptions('camions');
  const camionId = Form.useWatch('camionId');
  const { data: voyages } = useApi<Voyage[]>(camionId ? '/transport/voyages' : null,
    { debut: dayjs().subtract(3, 'month').format('YYYY-MM-DD'), fin: dayjs().format('YYYY-MM-DD'), camionId }, []);
  return (
    <Row gutter={16}>
      <Col span={8}>
        <Form.Item name="dateIncident" label="Date" rules={[{ required: true }]}>
          <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
        </Form.Item>
      </Col>
      <Col span={16}>
        <Form.Item name="camionId" label="Camion" rules={[{ required: true }]}>
          <Select showSearch optionFilterProp="label" options={camions} />
        </Form.Item>
      </Col>
      <Col span={12}>
        <Form.Item name="voyageId" label="Voyage concerné">
          <Select allowClear showSearch optionFilterProp="label" placeholder="Facultatif"
            options={(voyages ?? []).map((v) => ({ value: v.id, label: `${v.reference} - ${date(v.dateDepart)}` }))} />
        </Form.Item>
      </Col>
      <Col span={12}>
        <Form.Item name="lieu" label="Lieu"><Input /></Form.Item>
      </Col>
      <Col span={12}>
        <Form.Item name="motif" label="Motif" rules={[{ required: true }]}><Input placeholder="Panne, crevaison, accident..." /></Form.Item>
      </Col>
      <Col span={12}>
        <Form.Item name="depenses" label="Dépenses engagées"><MoneyInput /></Form.Item>
      </Col>
      <Col span={24}>
        <Form.Item name="description" label="Description"><Input.TextArea rows={3} /></Form.Item>
      </Col>
      <Col span={24}>
        <Form.Item name="justificatif" label="Reçu des dépenses"><JustificatifInput /></Form.Item>
      </Col>
    </Row>
  );
}

export default function Incidents() {
  return (
    <CrudPage<Incident>
      title="Incidents sur la route"
      subtitle="Date, motif et dépenses engagées (sorties de caisse imputées au compte 658)"
      endpoint="/transport/incidents"
      module="transport"
      entityLabel="incident"
      periodic
      dateFields={['dateIncident']}
      defaults={() => ({ dateIncident: dayjs() })}
      toForm={(i) => ({ ...i, camionId: i.camion.id, voyageId: i.voyage?.id })}
      searchText={(i) => `${i.camion.label} ${i.motif} ${i.lieu ?? ''}`}
      form={() => <IncidentForm />}
      csv={[
        { title: 'Date', value: (r) => date(r.dateIncident) },
        { title: 'Camion', value: (r) => r.camion.label },
        { title: 'Voyage', value: (r) => r.voyage?.label },
        { title: 'Lieu', value: (r) => r.lieu },
        { title: 'Motif', value: (r) => r.motif },
        { title: 'Dépenses', value: (r) => r.depenses },
      ]}
      columns={[
        { title: 'Date', dataIndex: 'dateIncident', render: date },
        { title: 'Camion', dataIndex: ['camion', 'label'] },
        { title: 'Voyage', dataIndex: ['voyage', 'label'], render: (v) => v ?? '—' },
        { title: 'Lieu', dataIndex: 'lieu' },
        { title: 'Motif', dataIndex: 'motif', render: (v) => <strong>{v}</strong> },
        { title: 'Description', dataIndex: 'description', ellipsis: true },
        { title: 'Dépenses', dataIndex: 'depenses', align: 'right', render: (v) => <Money value={v} /> },
        { title: 'Reçu', dataIndex: 'justificatif', align: 'center', render: (j) => <JustificatifLink value={j} /> },
      ]}
      tableSummary={(rows) => (
        <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={6}>Total</Table.Summary.Cell>
          <Table.Summary.Cell index={6} align="right"><Money value={sum([...rows], (r) => r.depenses)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={7} colSpan={2} />
        </Table.Summary.Row>
      )}
    />
  );
}
