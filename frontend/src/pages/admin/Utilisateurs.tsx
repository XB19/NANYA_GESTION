import { Alert, Col, Form, Input, Row, Select, Switch, Tag } from 'antd';
import CrudPage from '../../components/CrudPage';
import { useApi } from '../../hooks/useApi';
import type { User } from '../../api/types';
import { dateTime } from '../../utils/format';

interface RoleOpt { value: string; label: string; superviseur: boolean }

const DESCRIPTIONS: Record<string, string> = {
  ADMIN: 'Accès complet, gestion des utilisateurs et paramètres',
  CAISSIERE: 'Trésorerie, versements usine, avances, paiement des salaires, ventes',
  LOGISTICIEN: 'Voyages, incidents, dépenses camions, bons de chargement et d\'enlèvement',
  COMPTABLE: 'Comptabilité, RH et paie, saisie dans tous les modules opérationnels',
  DAF: 'Supervision : consultation de tous les chiffres, validation des congés',
  RESP_OPERATION: 'Supervision : consultation de tous les chiffres',
  GERANT: 'Supervision : consultation de tous les chiffres, validation des congés',
};

function UserForm({ editing }: { editing: User | null }) {
  const { data: roles } = useApi<RoleOpt[]>('/users/roles', undefined, []);
  const role = Form.useWatch('role');
  return (
    <Row gutter={16}>
      <Col span={12}><Form.Item name="username" label="Identifiant de connexion" rules={[{ required: true }]}><Input disabled={!!editing} /></Form.Item></Col>
      <Col span={12}><Form.Item name="nomComplet" label="Nom complet" rules={[{ required: true }]}><Input /></Form.Item></Col>
      <Col span={12}>
        <Form.Item name="role" label="Rôle" rules={[{ required: true }]}>
          <Select options={(roles ?? []).map((r) => ({ value: r.value, label: `${r.label}${r.superviseur ? ' (supervision)' : ''}` }))} />
        </Form.Item>
      </Col>
      <Col span={12}>
        <Form.Item name="password" label={editing ? 'Nouveau mot de passe (facultatif)' : 'Mot de passe'}
          rules={[{ required: !editing, message: 'Mot de passe obligatoire' }, { min: 6, message: '6 caractères minimum' }]}>
          <Input.Password autoComplete="new-password" />
        </Form.Item>
      </Col>
      <Col span={12}><Form.Item name="actif" label="Compte actif" valuePropName="checked"><Switch /></Form.Item></Col>
      {role && <Col span={24}><Alert type="info" showIcon message={DESCRIPTIONS[role]} /></Col>}
    </Row>
  );
}

export default function Utilisateurs() {
  return (
    <CrudPage<User>
      title="Utilisateurs"
      subtitle="Saisie : caissière, transport, comptable — Supervision : DAF, responsable opération, gérant"
      endpoint="/users"
      module="admin"
      entityLabel="utilisateur"
      defaults={() => ({ actif: true, role: 'CAISSIERE' })}
      toForm={(u) => ({ ...u, password: undefined })}
      toRequest={(v) => ({ ...v, password: v.password || null })}
      searchText={(u) => `${u.username} ${u.nomComplet} ${u.roleLibelle}`}
      form={(_, editing) => <UserForm editing={editing} />}
      columns={[
        { title: 'Nom', dataIndex: 'nomComplet', render: (v) => <strong>{v}</strong> },
        { title: 'Identifiant', dataIndex: 'username' },
        { title: 'Rôle', dataIndex: 'roleLibelle', render: (v, u) => <Tag color={u.superviseur ? 'gold' : u.role === 'ADMIN' ? 'purple' : 'blue'}>{v}</Tag> },
        { title: 'Dernière connexion', dataIndex: 'derniereConnexion', render: dateTime },
        { title: 'Statut', dataIndex: 'actif', render: (a) => (a ? <Tag color="green">Actif</Tag> : <Tag color="red">Désactivé</Tag>) },
      ]}
    />
  );
}
