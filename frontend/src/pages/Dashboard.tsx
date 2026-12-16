import { useState } from 'react';
import TamponAlerte from '../components/TamponAlerte';
import { Alert, Card, Col, Empty, Row, Space, Table, Tag } from 'antd';
import { BankOutlined, CarOutlined, FallOutlined, RiseOutlined, ShoppingOutlined, TeamOutlined } from '@ant-design/icons';
import { Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis, Cell, LabelList } from 'recharts';
import { useNavigate } from 'react-router-dom';
import PageHeader from '../components/PageHeader';
import MonthFilter, { currentMonth } from '../components/MonthFilter';
import StatCard from '../components/StatCard';
import Money from '../components/Money';
import ChartTooltip from '../components/ChartTooltip';
import { useApi } from '../hooks/useApi';
import type { Dashboard as DashboardData, TypeVoyage } from '../api/types';
import { fcfa, moisCourt, moisLabel, num, pct, tonnes } from '../utils/format';
import { CHART, TYPE_VOYAGE, TYPE_VOYAGE_COLOR } from '../utils/labels';
import { useAuth } from '../auth/AuthContext';

const compact = (v: number) => new Intl.NumberFormat('fr-FR', { notation: 'compact', maximumFractionDigits: 1 }).format(v);

export default function Dashboard() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [mois, setMois] = useState(currentMonth());
  const { data: d, loading } = useApi<DashboardData>('/dashboard', { mois });

  const parType = d
    ? (Object.keys(TYPE_VOYAGE) as TypeVoyage[]).map((t) => ({ type: t, label: TYPE_VOYAGE[t], value: d.recettesParType?.[t] ?? 0 }))
    : [];

  return (
    <>
      <PageHeader
        title={`Bonjour, ${user?.nomComplet?.split(' ')[0] ?? ''}`}
        subtitle={`Vue d'ensemble de l'activité — ${moisLabel(mois)}`}
        extra={<MonthFilter value={mois} onChange={setMois} />}
      />

      {d && <TamponAlerte solde={d.soldeTampon} />}

      {d && (d.voyagesRecusManquants > 0 || d.congesEnAttente > 0) && (
        <Space direction="vertical" style={{ width: '100%', marginBottom: 16 }}>
          {d.voyagesRecusManquants > 0 && (
            <Alert type="warning" showIcon message={`${d.voyagesRecusManquants} voyage(s) du mois avec des reçus non revenus`}
              action={<a onClick={() => navigate('/transport/situation')}>Voir</a>} />
          )}
          {d.congesEnAttente > 0 && (
            <Alert type="info" showIcon message={`${d.congesEnAttente} demande(s) de congé en attente de décision`}
              action={<a onClick={() => navigate('/rh/conges')}>Traiter</a>} />
          )}
        </Space>
      )}

      <Row gutter={[16, 16]}>
        <Col xs={24} sm={12} xl={5}>
          <StatCard loading={loading} label="Recettes transport" icon={<RiseOutlined />} value={fcfa(d?.recettesTransport)}
            sub={`${d?.nombreVoyages ?? 0} voyages · ${tonnes(d?.tonnageTransporte)}`} />
        </Col>
        <Col xs={24} sm={12} xl={5}>
          <StatCard loading={loading} label="Dépenses transport" icon={<FallOutlined />} color={CHART.depenses}
            value={fcfa(d?.depensesTransport)} sub="Charges de route, incidents, entretien" />
        </Col>
        <Col xs={24} sm={12} xl={5}>
          <StatCard loading={loading} label="Résultat transport" icon={<CarOutlined />} color="#2e9a7e"
            value={fcfa(d?.resultatTransport)} valueClass={d && d.resultatTransport < 0 ? 'neg' : ''}
            sub={`Marge ${pct(d?.margeTransportPct)} · ${d?.toursLocal ?? 0} local / ${d?.toursInter ?? 0} inter`} />
        </Col>
        <Col xs={24} sm={12} xl={5}>
          <StatCard loading={loading} label="Ventes de marchandises" icon={<ShoppingOutlined />} color="#2e9a7e"
            value={fcfa(d?.chiffreAffairesVentes)} sub={`${tonnes(d?.tonnageVendu)} · versé ${fcfa(d?.montantVerse)}`} />
        </Col>
        <Col xs={24} sm={24} xl={4}>
          <StatCard loading={loading} label="Trésorerie" icon={<BankOutlined />} color="#0796c9"
            value={fcfa(d?.tresorerie.total)} sub={`Caisse ${fcfa(d?.tresorerie.caisse)} · Banque ${fcfa(d?.tresorerie.banque)}`} />
        </Col>
      </Row>

      <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
        <Col xs={24} xl={14}>
          <Card title="Transport : recettes et dépenses sur 6 mois" bordered={false} loading={loading}>
            <ResponsiveContainer width="100%" height={300}>
              <BarChart data={d?.evolution ?? []} barGap={2} barCategoryGap="28%">
                <CartesianGrid stroke={CHART.grid} vertical={false} />
                <XAxis dataKey="mois" tickFormatter={moisCourt} tick={{ fill: '#64748b', fontSize: 12 }} axisLine={false} tickLine={false} />
                <YAxis tickFormatter={compact} tick={{ fill: '#64748b', fontSize: 12 }} axisLine={false} tickLine={false} width={56} />
                <Tooltip cursor={{ fill: '#f1f5f9' }} content={<ChartTooltip labelFormatter={moisLabel} />} />
                <Legend iconType="circle" wrapperStyle={{ fontSize: 13 }} />
                <Bar dataKey="recettesTransport" name="Recettes" fill={CHART.recettes} radius={[4, 4, 0, 0]} maxBarSize={28} />
                <Bar dataKey="depensesTransport" name="Dépenses" fill={CHART.depenses} radius={[4, 4, 0, 0]} maxBarSize={28} />
              </BarChart>
            </ResponsiveContainer>
          </Card>
        </Col>
        <Col xs={24} xl={10}>
          <Card title="Ventes de marchandises : chiffre d'affaires sur 6 mois" bordered={false} loading={loading}>
            <ResponsiveContainer width="100%" height={300}>
              <BarChart data={d?.evolution ?? []} barCategoryGap="30%">
                <CartesianGrid stroke={CHART.grid} vertical={false} />
                <XAxis dataKey="mois" tickFormatter={moisCourt} tick={{ fill: '#64748b', fontSize: 12 }} axisLine={false} tickLine={false} />
                <YAxis tickFormatter={compact} tick={{ fill: '#64748b', fontSize: 12 }} axisLine={false} tickLine={false} width={56} />
                <Tooltip cursor={{ fill: '#f1f5f9' }} content={<ChartTooltip labelFormatter={moisLabel} />} />
                <Bar dataKey="chiffreAffairesVentes" name="Chiffre d'affaires" fill="#2e9a7e" radius={[4, 4, 0, 0]} maxBarSize={32} />
              </BarChart>
            </ResponsiveContainer>
          </Card>
        </Col>
      </Row>

      <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
        <Col xs={24} xl={8}>
          <Card title="Recettes transport par activité" bordered={false} loading={loading}>
            <ResponsiveContainer width="100%" height={220}>
              <BarChart data={parType} layout="vertical" margin={{ left: 8, right: 110 }}>
                <XAxis type="number" hide />
                <YAxis type="category" dataKey="label" width={130} tick={{ fill: '#334155', fontSize: 13 }} axisLine={false} tickLine={false} />
                <Tooltip cursor={{ fill: '#f1f5f9' }} content={<ChartTooltip />} />
                <Bar dataKey="value" name="Recettes" radius={[0, 4, 4, 0]} barSize={22}>
                  {parType.map((p) => <Cell key={p.type} fill={TYPE_VOYAGE_COLOR[p.type]} />)}
                  <LabelList dataKey="value" position="right" formatter={(v: number) => fcfa(v)} style={{ fill: '#334155', fontSize: 12 }} />
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </Card>
        </Col>
        <Col xs={24} xl={8}>
          <Card title="Performance par camion" bordered={false} loading={loading}
            extra={<a onClick={() => navigate('/transport/situation')}>Détail</a>}>
            <Table size="small" pagination={false} rowKey="camionId" dataSource={d?.topCamions ?? []}
              locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Aucun voyage" /> }}
              columns={[
                { title: 'Camion', dataIndex: 'plaque', render: (v) => <strong>{v}</strong> },
                { title: 'Tours', dataIndex: 'nombreVoyages', align: 'center' },
                { title: 'Résultat', dataIndex: 'resultat', align: 'right', render: (v) => <Money value={v} signed /> },
                { title: 'Marge', dataIndex: 'margePct', align: 'right', render: (v) => <Tag color={v >= 20 ? 'green' : v >= 0 ? 'gold' : 'red'}>{pct(v)}</Tag> },
              ]} />
          </Card>
        </Col>
        <Col xs={24} xl={8}>
          <Card title="Tonnage vendu par région" bordered={false} loading={loading}>
            <Table size="small" pagination={false} rowKey="region" dataSource={d?.tonnageParRegion ?? []}
              locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Aucune vente" /> }}
              columns={[
                { title: 'Région', dataIndex: 'region' },
                { title: 'Tonnage', dataIndex: 'tonnage', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
                { title: 'CA', dataIndex: 'chiffreAffaires', align: 'right', render: (v) => <Money value={v} /> },
              ]} />
            <div style={{ marginTop: 16, display: 'flex', gap: 24, color: '#475569' }}>
              <span><TeamOutlined /> {num(d?.effectifActif, 0)} employés actifs</span>
              <span>Masse salariale : <strong className="num">{fcfa(d?.masseSalariale)}</strong></span>
            </div>
          </Card>
        </Col>
      </Row>
    </>
  );
}
