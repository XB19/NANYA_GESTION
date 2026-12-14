import { Col, DatePicker, Form, Input, Row, Select, Table, Tag } from 'antd';
import dayjs from 'dayjs';
import CrudPage from '../../components/CrudPage';
import { JustificatifInput, JustificatifLink } from '../../components/Justificatif';

import Money from '../../components/Money';
import { MoneyInput } from '../../components/fields';
import type { JustificatifRef } from '../../api/types';
import { date, sum } from '../../utils/format';
import { TYPE_VERSEMENT, opts } from '../../utils/labels';

export interface VersementRow {
  id: number;
  dateVersement: string;
  typeVersement: string;
  numeroCompte?: string;
  usine?: string;
  personneTitre?: string;
  personneNom?: string;
  reference: string;
  montant: number;
  montantCommande: number;
  solde: number;
  observations?: string;
  justificatif?: JustificatifRef;
}

export default function Versements() {
  return (
    <CrudPage<VersementRow>
      title="Versements à l'usine"
      subtitle="Chaque versement génère une sortie de caisse (espèces) ou de banque, imputée au compte fournisseur 401"
      endpoint="/ventes/versements"
      module="versement"
      entityLabel="versement"
      periodic
      dateFields={['dateVersement']}
      defaults={() => ({ dateVersement: dayjs(), typeVersement: 'VIREMENT', usine: 'CIMTOGO' })}
      searchText={(v) => `${v.reference} ${v.usine ?? ''} ${v.personneNom ?? ''}`}
      form={() => (
        <Row gutter={16}>
          <Col span={8}>
            <Form.Item name="dateVersement" label="Date de versement" rules={[{ required: true }]}>
              <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
            </Form.Item>
          </Col>
          <Col span={8}>
            <Form.Item name="typeVersement" label="Type de versement" rules={[{ required: true }]}>
              <Select options={opts(TYPE_VERSEMENT)} />
            </Form.Item>
          </Col>
          <Col span={8}>
            <Form.Item name="usine" label="Usine"><Input /></Form.Item>
          </Col>
          <Col span={12}>
            <Form.Item name="numeroCompte" label="Numéro de compte"><Input /></Form.Item>
          </Col>
          <Col span={12}>
            <Form.Item name="reference" label="Numéro de référence du versement" rules={[{ required: true }]}><Input /></Form.Item>
          </Col>
          <Col span={8}>
            <Form.Item name="personneTitre" label="Personne ayant versé : titre"><Input placeholder="Gérant, caissière..." /></Form.Item>
          </Col>
          <Col span={16}>
            <Form.Item name="personneNom" label="Nom"><Input /></Form.Item>
          </Col>
          <Col span={12}>
            <Form.Item name="montant" label="Montant versé" rules={[{ required: true }]}><MoneyInput /></Form.Item>
          </Col>
          <Col span={12}>
            <Form.Item name="justificatif" label="Bordereau / reçu de versement"><JustificatifInput /></Form.Item>
          </Col>
          <Col span={24}>
            <Form.Item name="observations" label="Observations"><Input.TextArea rows={2} /></Form.Item>
          </Col>
        </Row>
      )}
      csv={[
        { title: 'Date', value: (r) => date(r.dateVersement) },
        { title: 'Type', value: (r) => TYPE_VERSEMENT[r.typeVersement] },
        { title: 'Référence', value: (r) => r.reference },
        { title: 'Usine', value: (r) => r.usine },
        { title: 'Compte', value: (r) => r.numeroCompte },
        { title: 'Versé par', value: (r) => `${r.personneTitre ?? ''} ${r.personneNom ?? ''}`.trim() },
        { title: 'Montant', value: (r) => r.montant },
        { title: 'Commandé', value: (r) => r.montantCommande },
        { title: 'Solde', value: (r) => r.solde },
      ]}
      columns={[
        { title: 'Date', dataIndex: 'dateVersement', render: date },
        { title: 'Référence', dataIndex: 'reference', render: (v) => <strong>{v}</strong> },
        { title: 'Type', dataIndex: 'typeVersement', render: (t) => <Tag>{TYPE_VERSEMENT[t]}</Tag> },
        { title: 'Usine', dataIndex: 'usine' },
        { title: 'N° compte', dataIndex: 'numeroCompte' },
        { title: 'Versé par', key: 'pers', render: (_, r) => `${r.personneTitre ? r.personneTitre + ' : ' : ''}${r.personneNom ?? ''}` },
        { title: 'Montant versé', dataIndex: 'montant', align: 'right', render: (v) => <Money value={v} strong /> },
        { title: 'Commandé', dataIndex: 'montantCommande', align: 'right', render: (v) => <Money value={v} /> },
        { title: 'Disponible', dataIndex: 'solde', align: 'right', render: (v) => <Money value={v} signed /> },
        { title: 'Reçu', dataIndex: 'justificatif', align: 'center', render: (j) => <JustificatifLink value={j} /> },
      ]}
      tableSummary={(rows) => (
        <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={6}>Montant total versé</Table.Summary.Cell>
          <Table.Summary.Cell index={6} align="right"><Money value={sum([...rows], (r) => r.montant)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={7} align="right"><Money value={sum([...rows], (r) => r.montantCommande)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={8} align="right"><Money value={sum([...rows], (r) => r.solde)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={9} colSpan={2} />
        </Table.Summary.Row>
      )}
    />
  );
}
