import { Alert, Col, DatePicker, Form, Input, Row } from 'antd';
import dayjs from 'dayjs';
import CrudPage from '../../components/CrudPage';
import Money from '../../components/Money';
import { MoneyInput } from '../../components/fields';
import type { PrixStandard as Prix } from '../../api/types';
import { date } from '../../utils/format';

export default function PrixStandard() {
  return (
    <CrudPage<Prix>
      title="Prix standard de vente"
      subtitle="Prix par tonne fixé par l'État : base de calcul du solde tampon"
      endpoint="/ventes/prix-standard"
      module="vente"
      entityLabel="prix standard"
      dateFields={['dateEffet']}
      defaults={() => ({ dateEffet: dayjs() })}
      summary={() => (
        <Alert type="info" showIcon style={{ marginBottom: 16 }}
          message="Chaque vente est comparée au prix standard en vigueur à sa date."
          description="Quand l'État change le prix, ajoutez une nouvelle ligne avec la date d'effet : les ventes précédentes gardent l'ancien prix. Un prix pour une région précise remplace le prix général pour cette région." />
      )}
      form={() => (
        <Row gutter={16}>
          <Col span={8}>
            <Form.Item name="dateEffet" label="En vigueur à partir du" rules={[{ required: true }]}>
              <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
            </Form.Item>
          </Col>
          <Col span={8}>
            <Form.Item name="prixTonne" label="Prix standard (par tonne)" rules={[{ required: true }]}><MoneyInput /></Form.Item>
          </Col>
          <Col span={8}>
            <Form.Item name="region" label="Région" tooltip="Laisser vide pour toutes les régions">
              <Input placeholder="Toutes les régions" />
            </Form.Item>
          </Col>
          <Col span={24}>
            <Form.Item name="observations" label="Observations"><Input placeholder="Arrêté, communiqué..." /></Form.Item>
          </Col>
        </Row>
      )}
      columns={[
        { title: 'En vigueur depuis', dataIndex: 'dateEffet', render: date },
        { title: 'Région', dataIndex: 'region', render: (v) => v || 'Toutes les régions' },
        { title: 'Prix / tonne', dataIndex: 'prixTonne', align: 'right', render: (v) => <Money value={v} strong /> },
        { title: 'Observations', dataIndex: 'observations' },
      ]}
    />
  );
}
