import { useMemo, useState } from 'react';
import { Outlet, useLocation, useNavigate } from 'react-router-dom';
import { App, Avatar, Dropdown, Form, Input, Layout, Menu, Modal, Space, Tag, Typography, type MenuProps } from 'antd';
import {
  AccountBookOutlined, AppstoreOutlined, BankOutlined, CarOutlined, DashboardOutlined, KeyOutlined,
  LogoutOutlined, SettingOutlined, ShoppingCartOutlined, TeamOutlined, UserOutlined, WalletOutlined,
} from '@ant-design/icons';
import { useAuth } from '../auth/AuthContext';
import { api, errorMessage } from '../api/client';
import SyncIndicateur from '../components/SyncIndicateur';

const { Sider, Header, Content } = Layout;

export default function AppLayout() {
  const { user, logout, canRead } = useAuth();
  const { message } = App.useApp();
  const navigate = useNavigate();
  const location = useLocation();
  const [collapsed, setCollapsed] = useState(false);
  const [pwdOpen, setPwdOpen] = useState(false);
  const [pwdForm] = Form.useForm();

  const items: MenuProps['items'] = useMemo(() => {
    const list: MenuProps['items'] = [
      { key: '/', icon: <DashboardOutlined />, label: 'Tableau de bord' },
      {
        key: 'transport', icon: <CarOutlined />, label: 'Transport', children: [
          { key: '/transport/voyages', label: 'Voyages' },
          { key: '/transport/incidents', label: 'Incidents de route' },
          { key: '/transport/depenses', label: 'Dépenses camions' },
          { key: '/transport/situation', label: 'Situation (mois / année)' },
        ],
      },
      {
        key: 'ventes', icon: <ShoppingCartOutlined />, label: 'Vente de marchandises', children: [
          { key: '/ventes/versements', label: 'Versements usine' },
          { key: '/ventes/commandes', label: 'Bons de commande' },
          { key: '/ventes/enlevements', label: "Bons d'enlèvement" },
          { key: '/ventes/chargements', label: 'Bons de chargement' },
          { key: '/ventes/prix-standard', label: 'Prix standard (État)' },
          { key: '/ventes/situation', label: 'Situation (mois / année)' },
        ],
      },
      ...(canRead('tresorerie') ? [{ key: '/tresorerie', icon: <WalletOutlined />, label: 'Trésorerie' }] : []),
      {
        key: 'compta', icon: <AccountBookOutlined />, label: 'Comptabilité', children: [
          ...(canRead('comptaDetail') ? [
            { key: '/compta/ecritures', label: 'Journal des écritures' },
            { key: '/compta/grand-livre', label: 'Grand livre' },
          ] : []),
          { key: '/compta/balance', label: 'Balance' },
          { key: '/compta/resultat', label: 'Compte de résultat' },
          { key: '/compta/plan', label: 'Plan comptable' },
          ...(canRead('comptaDetail') ? [{ key: '/compta/import-sage', label: 'Import Sage' }] : []),
        ],
      },
      ...(canRead('paie') ? [{
        key: 'rh', icon: <TeamOutlined />, label: 'Ressources humaines', children: [
          ...(canRead('rh') ? [
            { key: '/rh/employes', label: 'Employés' },
            { key: '/rh/conges', label: 'Congés & absences' },
          ] : []),
          { key: '/rh/avances', label: 'Avances sur salaire' },
          { key: '/rh/paie', label: 'Paie' },
        ],
      }] : []),
      {
        key: 'ref', icon: <AppstoreOutlined />, label: 'Référentiels', children: [
          { key: '/referentiels/camions', label: 'Camions' },
          { key: '/referentiels/clients', label: 'Clients' },
          { key: '/referentiels/intermediaires', label: 'Intermédiaires' },
        ],
      },
    ];
    const admin = [];
    if (user?.role === 'ADMIN') admin.push({ key: '/admin/utilisateurs', label: 'Utilisateurs' });
    if (user?.role === 'ADMIN') admin.push({ key: '/admin/synchronisation', label: 'Synchronisation' });
    admin.push({ key: '/admin/parametres', label: 'Paramètres' });
    list.push({ key: 'admin', icon: <SettingOutlined />, label: 'Administration', children: admin });
    return list;
  }, [user, canRead]);

  const selected = location.pathname === '/' ? '/' : location.pathname.replace(/\/$/, '');
  const openKey = selected.split('/')[1];
  const defaultOpen = [{ referentiels: 'ref' }[openKey] ?? openKey];

  const changePassword = async () => {
    const v = await pwdForm.validateFields();
    try {
      await api.post('/auth/password', { ancien: v.ancien, nouveau: v.nouveau });
      message.success('Mot de passe modifié');
      setPwdOpen(false);
      pwdForm.resetFields();
    } catch (e) {
      message.error(errorMessage(e));
    }
  };

  return (
    <Layout style={{ minHeight: '100%' }}>
      <Sider width={250} collapsible collapsed={collapsed} onCollapse={setCollapsed} className="no-print"
        style={{ position: 'sticky', top: 0, height: '100vh', overflow: 'auto' }}>
        <div className={`app-logo${collapsed ? ' collapsed' : ''}`}>
          <span className="app-logo-tile"><img src="/logo.png" alt="Nanya" /></span>
          {!collapsed && (
            <div>
              Nanya
              <small>Nous accompagnons vos initiatives</small>
            </div>
          )}
        </div>
        <Menu theme="dark" mode="inline" items={items} selectedKeys={[selected]} defaultOpenKeys={defaultOpen}
          onClick={(e) => navigate(e.key)} style={{ padding: '8px 6px', border: 0 }} />
      </Sider>
      <Layout>
        <Header className="no-print" style={{
          display: 'flex', alignItems: 'center', justifyContent: 'flex-end', padding: '0 24px',
          borderBottom: '1px solid #e8edf3', position: 'sticky', top: 0, zIndex: 10,
        }}>
          <SyncIndicateur />
          <Dropdown
            menu={{
              items: [
                { key: 'pwd', icon: <KeyOutlined />, label: 'Changer mon mot de passe', onClick: () => setPwdOpen(true) },
                { type: 'divider' },
                { key: 'logout', icon: <LogoutOutlined />, label: 'Se déconnecter', danger: true, onClick: logout },
              ],
            }}
          >
            <Space style={{ cursor: 'pointer' }}>
              <Avatar style={{ background: '#3b6cc7' }} icon={<UserOutlined />} />
              <div style={{ lineHeight: 1.2 }}>
                <Typography.Text strong>{user?.nomComplet}</Typography.Text>
                <div>
                  <Tag color={user?.superviseur ? 'gold' : 'blue'} style={{ marginTop: 2 }}>
                    {user?.roleLibelle}{user?.superviseur ? ' · lecture' : ''}
                  </Tag>
                </div>
              </div>
            </Space>
          </Dropdown>
        </Header>
        <Content style={{ padding: 24, maxWidth: 1600, width: '100%', margin: '0 auto' }}>
          <Outlet />
        </Content>
      </Layout>

      <Modal title={<Space><BankOutlined />Changer mon mot de passe</Space>} open={pwdOpen}
        onCancel={() => setPwdOpen(false)} onOk={changePassword} okText="Valider" cancelText="Annuler" destroyOnClose>
        <Form form={pwdForm} layout="vertical">
          <Form.Item name="ancien" label="Mot de passe actuel" rules={[{ required: true }]}>
            <Input.Password />
          </Form.Item>
          <Form.Item name="nouveau" label="Nouveau mot de passe" rules={[{ required: true, min: 6, message: '6 caractères minimum' }]}>
            <Input.Password />
          </Form.Item>
          <Form.Item name="confirm" label="Confirmation" dependencies={['nouveau']}
            rules={[{ required: true }, ({ getFieldValue }) => ({
              validator: (_, v) => (v === getFieldValue('nouveau') ? Promise.resolve() : Promise.reject(new Error('Les mots de passe ne correspondent pas'))),
            })]}>
            <Input.Password />
          </Form.Item>
        </Form>
      </Modal>
    </Layout>
  );
}
