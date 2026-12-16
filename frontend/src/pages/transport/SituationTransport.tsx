import { useState } from 'react';
import { Button, Card, Col, DatePicker, Descriptions, Empty, Row, Segmented, Table, Tag } from 'antd';
import dayjs from 'dayjs';
import { DownloadOutlined, PrinterOutlined } from '@ant-design/icons';
import PageHeader from '../../components/PageHeader';
import MonthFilter, { currentMonth } from '../../components/MonthFilter';
import StatCard from '../../components/StatCard';
import Money from '../../components/Money';
import { useApi } from '../../hooks/useApi';
import type { CamionPerformance, ChargeType, MoisResultat, SituationTransport as Situation, TypeVoyage } from '../../api/types';
import { date, fcfa, moisLabel, pct, tonnes } from '../../utils/format';
import { CATEGORIE_DEPENSE, CHARGE, TYPE_VOYAGE } from '../../utils/labels';
import { exportCsv } from '../../utils/exportCsv';

export default function SituationTransport() {
  const [vue, setVue] = useState<'mois' | 'annee'>('mois');
  const [mois, setMois] = useState(currentMonth());
  const [annee, setAnnee] = useState(dayjs().year());
  const annuel = vue === 'annee';
  const { data: s, loading } = useApi<Situation>('/transport/situation', annuel ? { annee } : { mois });
  const periode = annuel ? `année ${annee}` : moisLabel(mois);

  const exporterMois = () => s && exportCsv(`resultat-transport-${annee}`, [
    { title: 'Mois', value: (r: MoisResultat) => moisLabel(r.mois) },
    { title: 'Voyages', value: (r) => r.nombreVoyages },
    { title: 'Tonnage', value: (r) => r.tonnage },
    { title: 'Recettes', value: (r) => r.recettes },
    { title: 'Charges voyages', value: (r) => r.chargesVoyages },
    { title: 'Incidents', value: (r) => r.incidents },
    { title: 'Autres dépenses', value: (r) => r.autresDepenses },
    { title: 'Total dépenses', value: (r) => r.totalDepenses },
    { title: 'Résultat', value: (r) => r.resultat },
    { title: 'Marge %', value: (r) => r.margePct },
  ], s.parMois);

  const exporter = () => s && exportCsv(`indicateurs-camions-${annuel ? annee : mois}`, [
    { title: 'Camion', value: (r: CamionPerformance) => r.plaque },
    { title: 'Tours local', value: (r) => r.toursLocal },
    { title: 'Tours inter', value: (r) => r.toursInter },
    { title: 'Tonnage', value: (r) => r.tonnage },
    { title: 'Recettes', value: (r) => r.recettes },
    { title: 'Charges voyages', value: (r) => r.chargesVoyages },
    { title: 'Incidents', value: (r) => r.incidents },
    { title: 'Autres dépenses', value: (r) => r.autresDepenses },
    { title: 'Total dépenses', value: (r) => r.totalDepenses },
    { title: 'Résultat', value: (r) => r.resultat },
    { title: 'Marge %', value: (r) => r.margePct },
    { title: 'Recette / tour', value: (r) => r.recetteMoyenneParTour },
    { title: 'Coût / tour', value: (r) => r.coutMoyenParTour },
    { title: 'Carburant / recettes %', value: (r) => r.ratioCarburantPct },
  ], s.camions);

  return (
    <div className="print-area">
      <PageHeader
        title={annuel ? 'Situation annuelle du transport' : 'Situation mensuelle du transport'}
        subtitle={`Recettes, dépenses et indicateurs de performance par camion — ${periode}`}
        extra={<>
          <Segmented value={vue} onChange={(v) => setVue(v as 'mois' | 'annee')}
            options={[{ value: 'mois', label: 'Mois' }, { value: 'annee', label: 'Année' }]} />
          {annuel
            ? <DatePicker picker="year" allowClear={false} value={dayjs().year(annee)} format="YYYY"
                onChange={(d) => d && setAnnee(d.year())} style={{ width: 110 }} />
            : <MonthFilter value={mois} onChange={setMois} />}
          <Button icon={<DownloadOutlined />} onClick={exporter}>Exporter</Button>
          <Button icon={<PrinterOutlined />} onClick={() => window.print()}>Imprimer</Button>
        </>}
      />

      <Row gutter={[16, 16]}>
        <Col xs={12} xl={6}><StatCard loading={loading} label="Recettes" value={fcfa(s?.recettes)} sub={`${s?.nombreVoyages ?? 0} voyages · ${tonnes(s?.tonnage)}`} /></Col>
        <Col xs={12} xl={6}><StatCard loading={loading} label="Dépenses" color="#d64545" value={fcfa(s?.totalDepenses)}
          sub={`Route ${fcfa(s?.chargesVoyages)} · incidents ${fcfa(s?.incidents)} · autres ${fcfa(s?.autresDepenses)}`} /></Col>
        <Col xs={12} xl={6}><StatCard loading={loading} label="Résultat" color="#2e9a7e" value={fcfa(s?.resultat)}
          valueClass={s && s.resultat < 0 ? 'neg' : ''} sub={`Marge ${pct(s?.margePct)}`} /></Col>
        <Col xs={12} xl={6}><StatCard loading={loading} label="Nombre de tours" color="#2e9a7e"
          value={`${s?.toursLocal ?? 0} local · ${s?.toursInter ?? 0} inter`} /></Col>
      </Row>

      {annuel && (
        <Card title={`Résultat mois par mois — ${annee}`} bordered={false} style={{ marginTop: 16 }} loading={loading}
          extra={<Button size="small" icon={<DownloadOutlined />} onClick={exporterMois}>Exporter</Button>}>
          <Table<MoisResultat> size="small" pagination={false} rowKey="mois" dataSource={s?.parMois ?? []}
            scroll={{ x: 'max-content' }}
            columns={[
              { title: 'Mois', dataIndex: 'mois', render: (m) => <strong style={{ textTransform: 'capitalize' }}>{moisLabel(m)}</strong> },
              { title: 'Voyages', dataIndex: 'nombreVoyages', align: 'center' },
              { title: 'Tonnage', dataIndex: 'tonnage', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
              { title: 'Recettes', dataIndex: 'recettes', align: 'right', render: (v) => <Money value={v} /> },
              { title: 'Charges route', dataIndex: 'chargesVoyages', align: 'right', render: (v) => <Money value={v} /> },
              { title: 'Incidents', dataIndex: 'incidents', align: 'right', render: (v) => <Money value={v} /> },
              { title: 'Autres dép.', dataIndex: 'autresDepenses', align: 'right', render: (v) => <Money value={v} /> },
              { title: 'Total dépenses', dataIndex: 'totalDepenses', align: 'right', render: (v) => <Money value={v} /> },
              { title: 'Résultat', dataIndex: 'resultat', align: 'right', render: (v) => <Money value={v} signed strong /> },
              { title: 'Marge', dataIndex: 'margePct', align: 'right', render: (v, r) => r.recettes ? <Tag color={v >= 20 ? 'green' : v >= 0 ? 'gold' : 'red'}>{pct(v)}</Tag> : '—' },
            ]}
            summary={() => s && (
              <Table.Summary.Row style={{ fontWeight: 600 }}>
                <Table.Summary.Cell index={0}>Total {annee}</Table.Summary.Cell>
                <Table.Summary.Cell index={1} align="center">{s.nombreVoyages}</Table.Summary.Cell>
                <Table.Summary.Cell index={2} align="right"><span className="num">{tonnes(s.tonnage)}</span></Table.Summary.Cell>
                <Table.Summary.Cell index={3} align="right"><Money value={s.recettes} /></Table.Summary.Cell>
                <Table.Summary.Cell index={4} align="right"><Money value={s.chargesVoyages} /></Table.Summary.Cell>
                <Table.Summary.Cell index={5} align="right"><Money value={s.incidents} /></Table.Summary.Cell>
                <Table.Summary.Cell index={6} align="right"><Money value={s.autresDepenses} /></Table.Summary.Cell>
                <Table.Summary.Cell index={7} align="right"><Money value={s.totalDepenses} /></Table.Summary.Cell>
                <Table.Summary.Cell index={8} align="right"><Money value={s.resultat} signed strong /></Table.Summary.Cell>
                <Table.Summary.Cell index={9} align="right">{pct(s.margePct)}</Table.Summary.Cell>
              </Table.Summary.Row>
            )} />
        </Card>
      )}

      <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
        <Col xs={24} xl={8}>
          <Card title="Par activité" bordered={false} loading={loading}>
            <Table size="small" pagination={false} rowKey="type"
              dataSource={(Object.keys(TYPE_VOYAGE) as TypeVoyage[]).map((t) => ({
                type: t, recettes: s?.recettesParType?.[t] ?? 0, charges: s?.chargesParType?.[t] ?? 0,
              }))}
              columns={[
                { title: 'Activité', dataIndex: 'type', render: (t: TypeVoyage) => TYPE_VOYAGE[t] },
                { title: "Chiffre d'affaires", dataIndex: 'recettes', align: 'right', render: (v) => <Money value={v} /> },
                { title: 'Charges', dataIndex: 'charges', align: 'right', render: (v) => <Money value={v} /> },
              ]} />
          </Card>
        </Col>
        <Col xs={24} xl={8}>
          <Card title="Charges de route par nature" bordered={false} loading={loading}>
            <Table size="small" pagination={false} rowKey="k"
              dataSource={Object.entries(s?.chargesParNature ?? {}).map(([k, v]) => ({ k, v })).sort((a, b) => b.v - a.v)}
              columns={[
                { title: 'Nature', dataIndex: 'k', render: (k: ChargeType) => CHARGE[k] },
                { title: 'Montant', dataIndex: 'v', align: 'right', render: (v) => <Money value={v} /> },
              ]} />
          </Card>
        </Col>
        <Col xs={24} xl={8}>
          <Card title={annuel ? "Autres dépenses de l'année" : 'Autres dépenses du mois'} bordered={false} loading={loading}>
            <Table size="small" pagination={false} rowKey="k"
              locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Aucune" /> }}
              dataSource={Object.entries(s?.depensesParCategorie ?? {}).map(([k, v]) => ({ k, v }))}
              columns={[
                { title: 'Rubrique', dataIndex: 'k', render: (k) => CATEGORIE_DEPENSE[k] },
                { title: 'Montant', dataIndex: 'v', align: 'right', render: (v) => <Money value={v} /> },
              ]} />
          </Card>
        </Col>
      </Row>

      <Card title={annuel ? `Résultat annuel par camion — ${annee}` : 'Indicateurs de performance par camion'} bordered={false} style={{ marginTop: 16 }} loading={loading}>
        <Table<CamionPerformance> size="small" pagination={false} rowKey="camionId" dataSource={s?.camions ?? []}
          scroll={{ x: 'max-content' }}
          columns={[
            { title: 'Camion', dataIndex: 'plaque', fixed: 'left', render: (v) => <strong>{v}</strong> },
            { title: 'Local', dataIndex: 'toursLocal', align: 'center' },
            { title: 'Inter', dataIndex: 'toursInter', align: 'center' },
            { title: 'Tonnage', dataIndex: 'tonnage', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
            { title: 'Recettes', dataIndex: 'recettes', align: 'right', render: (v) => <Money value={v} /> },
            { title: 'Charges route', dataIndex: 'chargesVoyages', align: 'right', render: (v) => <Money value={v} /> },
            { title: 'Incidents', dataIndex: 'incidents', align: 'right', render: (v) => <Money value={v} /> },
            { title: 'Autres dép.', dataIndex: 'autresDepenses', align: 'right', render: (v) => <Money value={v} /> },
            { title: 'Résultat', dataIndex: 'resultat', align: 'right', render: (v) => <Money value={v} signed strong />, sorter: (a, b) => a.resultat - b.resultat },
            { title: 'Marge', dataIndex: 'margePct', align: 'right', render: (v) => <Tag color={v >= 20 ? 'green' : v >= 0 ? 'gold' : 'red'}>{pct(v)}</Tag> },
            { title: 'Recette / tour', dataIndex: 'recetteMoyenneParTour', align: 'right', render: (v) => <Money value={v} /> },
            { title: 'Coût / tour', dataIndex: 'coutMoyenParTour', align: 'right', render: (v) => <Money value={v} /> },
            { title: 'Carburant / CA', dataIndex: 'ratioCarburantPct', align: 'right', render: (v) => <span className="num">{pct(v)}</span> },
            { title: 'Reçus manquants', dataIndex: 'voyagesRecusManquants', align: 'center', render: (v) => v ? <Tag color="orange">{v}</Tag> : '—' },
          ]} />
      </Card>

      <Card title="Voyages dont tous les reçus ne sont pas revenus" bordered={false} style={{ marginTop: 16 }} loading={loading}>
        {s && s.voyagesRecusManquants.length === 0 ? (
          <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Tous les reçus sont revenus" />
        ) : (
          <Table size="small" pagination={false} rowKey="id" dataSource={s?.voyagesRecusManquants ?? []}
            columns={[
              { title: 'Référence', dataIndex: 'reference' },
              { title: 'Camion', dataIndex: ['camion', 'label'] },
              { title: 'Date', dataIndex: 'dateDepart', render: date },
              { title: 'Activité', dataIndex: 'type', render: (t: TypeVoyage) => TYPE_VOYAGE[t] },
              { title: 'Reçus manquants', dataIndex: 'recusManquants', render: (v) => v || 'Non précisé' },
            ]} />
        )}
      </Card>
      {s && (
        <Descriptions size="small" style={{ marginTop: 12 }} column={1}>
          <Descriptions.Item label="Période">{date(s.debut)} au {date(s.fin)}</Descriptions.Item>
        </Descriptions>
      )}
    </div>
  );
}
