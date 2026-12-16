import { useState } from 'react';
import { Alert, Button, Card, Col, DatePicker, Row, Segmented, Table, Tag, Typography } from 'antd';
import { Link } from 'react-router-dom';
import dayjs from 'dayjs';
import { DownloadOutlined, PrinterOutlined } from '@ant-design/icons';
import PageHeader from '../../components/PageHeader';
import MonthFilter, { currentMonth } from '../../components/MonthFilter';
import StatCard from '../../components/StatCard';
import Money from '../../components/Money';
import { useApi } from '../../hooks/useApi';
import type { LigneTampon, MoisVente, SituationVente, Tampon } from '../../api/types';
import TamponAlerte from '../../components/TamponAlerte';
import { date, fcfa, moisLabel, pct, sum, tonnes } from '../../utils/format';
import { exportCsv } from '../../utils/exportCsv';

export default function SituationVentes() {
  const [vue, setVue] = useState<'mois' | 'annee'>('mois');
  const [mois, setMois] = useState(currentMonth());
  const [annee, setAnnee] = useState(dayjs().year());
  const annuel = vue === 'annee';
  const { data: s, loading } = useApi<SituationVente>('/ventes/situation', annuel ? { annee } : { mois });
  const periode = annuel ? `année ${annee}` : moisLabel(mois);
  const { data: tp, loading: chargeTampon } = useApi<Tampon>('/ventes/tampon', annuel ? { annee } : { mois });
  const marge = (r: { chiffreAffaires: number; margeBrute: number }) =>
    r.chiffreAffaires ? (r.margeBrute / r.chiffreAffaires) * 100 : 0;

  const exporterMois = () => s && exportCsv(`resultat-ventes-${annee}`, [
    { title: 'Mois', value: (r: MoisVente) => moisLabel(r.mois) },
    { title: 'Tonnage vendu', value: (r) => r.tonnage },
    { title: "Chiffre d'affaires", value: (r) => r.chiffreAffaires },
    { title: "Coût d'achat", value: (r) => r.coutAchat },
    { title: 'Transport', value: (r) => r.transport },
    { title: 'Marge brute', value: (r) => r.margeBrute },
    { title: 'Marge %', value: (r) => Math.round(marge(r) * 10) / 10 },
    { title: 'Versé à l\'usine', value: (r) => r.montantVerse },
    { title: 'Commandes', value: (r) => r.montantCommandes },
    { title: 'Tonnage commandé', value: (r) => r.quantiteCommandee },
  ], s.parMois);

  return (
    <div className="print-area">
      <PageHeader
        title={annuel ? 'Situation annuelle des ventes' : 'Informations fin du mois'}
        subtitle={`Situation des ventes et état du transport — ${periode}`}
        extra={<>
          <Segmented value={vue} onChange={(v) => setVue(v as 'mois' | 'annee')}
            options={[{ value: 'mois', label: 'Mois' }, { value: 'annee', label: 'Année' }]} />
          {annuel
            ? <DatePicker picker="year" allowClear={false} value={dayjs().year(annee)} format="YYYY"
                onChange={(d) => d && setAnnee(d.year())} style={{ width: 110 }} />
            : <MonthFilter value={mois} onChange={setMois} />}
          <Button icon={<DownloadOutlined />} onClick={() => s && exportCsv(`etat-transport-${annuel ? annee : mois}`, [
            { title: "Date d'enlèvement", value: (r: SituationVente['etatTransport'][number]) => date(r.dateEnlevement) },
            { title: 'Date de chargement', value: (r) => date(r.dateChargement) },
            { title: "N° bon d'enlèvement", value: (r) => r.numeroEnlevement },
            { title: 'N° bon de chargement', value: (r) => r.numeroChargement },
            { title: 'Numéro de plaque', value: (r) => r.plaque },
            { title: 'Destination', value: (r) => r.destination },
            { title: 'Quantité', value: (r) => r.quantite },
            { title: 'Prix / t', value: (r) => r.prixTransportTonne },
            { title: 'Montant transport', value: (r) => r.montantTransport },
          ], s.etatTransport)}>Exporter</Button>
          <Button icon={<PrinterOutlined />} onClick={() => window.print()}>Imprimer</Button>
        </>}
      />

      {tp && <TamponAlerte solde={tp.soldeActuel} lien={false} />}

      <Row gutter={[16, 16]}>
        <Col xs={12} xl={6}><StatCard loading={loading} label="Chiffre d'affaires des ventes" value={fcfa(s?.chiffreAffaires)} sub={tonnes(s?.tonnage)} /></Col>
        <Col xs={12} xl={6}><StatCard loading={loading} label="Prix unitaire moyen" color="#2e9a7e" value={`${fcfa(s?.prixUnitaireMoyen)} / t`} /></Col>
        <Col xs={12} xl={6}><StatCard loading={loading} label="Montant total versé" color="#d97706" value={fcfa(s?.montantTotalVerse)}
          sub={`Commandes : ${fcfa(s?.montantCommandes)} · ${tonnes(s?.quantiteCommandee)}`} /></Col>
        <Col xs={12} xl={6}><StatCard loading={loading} label="Marge brute estimée" color="#2e9a7e" value={fcfa(s?.margeBrute)}
          valueClass={s && s.margeBrute < 0 ? 'neg' : ''} sub={`Après achat et transport (${fcfa(s?.totalTransport)})`} /></Col>
      </Row>

      {annuel && (
        <Card title={`Résultat des ventes mois par mois — ${annee}`} bordered={false} style={{ marginTop: 16 }} loading={loading}
          extra={<Button size="small" icon={<DownloadOutlined />} onClick={exporterMois}>Exporter</Button>}>
          <Table<MoisVente> size="small" pagination={false} rowKey="mois" dataSource={s?.parMois ?? []}
            scroll={{ x: 'max-content' }}
            columns={[
              { title: 'Mois', dataIndex: 'mois', render: (m) => <strong style={{ textTransform: 'capitalize' }}>{moisLabel(m)}</strong> },
              { title: 'Tonnage vendu', dataIndex: 'tonnage', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
              { title: "Chiffre d'affaires", dataIndex: 'chiffreAffaires', align: 'right', render: (v) => <Money value={v} /> },
              { title: "Coût d'achat", dataIndex: 'coutAchat', align: 'right', render: (v) => <Money value={v} /> },
              { title: 'Transport', dataIndex: 'transport', align: 'right', render: (v) => <Money value={v} /> },
              { title: 'Marge brute', dataIndex: 'margeBrute', align: 'right', render: (v) => <Money value={v} signed strong /> },
              { title: 'Marge', key: 'pct', align: 'right', render: (_, r) => r.chiffreAffaires
                ? <Tag color={marge(r) >= 10 ? 'green' : marge(r) >= 0 ? 'gold' : 'red'}>{pct(marge(r))}</Tag> : '—' },
              { title: "Versé à l'usine", dataIndex: 'montantVerse', align: 'right', render: (v) => <Money value={v} /> },
              { title: 'Commandes', dataIndex: 'montantCommandes', align: 'right', render: (v) => <Money value={v} /> },
            ]}
            summary={() => s && (
              <Table.Summary.Row style={{ fontWeight: 600 }}>
                <Table.Summary.Cell index={0}>Total {annee}</Table.Summary.Cell>
                <Table.Summary.Cell index={1} align="right"><span className="num">{tonnes(s.tonnage)}</span></Table.Summary.Cell>
                <Table.Summary.Cell index={2} align="right"><Money value={s.chiffreAffaires} /></Table.Summary.Cell>
                <Table.Summary.Cell index={3} align="right"><Money value={sum([...s.parMois], (r) => r.coutAchat)} /></Table.Summary.Cell>
                <Table.Summary.Cell index={4} align="right"><Money value={s.totalTransport} /></Table.Summary.Cell>
                <Table.Summary.Cell index={5} align="right"><Money value={s.margeBrute} signed strong /></Table.Summary.Cell>
                <Table.Summary.Cell index={6} align="right">{pct(marge(s))}</Table.Summary.Cell>
                <Table.Summary.Cell index={7} align="right"><Money value={s.montantTotalVerse} /></Table.Summary.Cell>
                <Table.Summary.Cell index={8} align="right"><Money value={s.montantCommandes} /></Table.Summary.Cell>
              </Table.Summary.Row>
            )} />
        </Card>
      )}

      <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
        <Col xs={24} xl={9}>
          <Card title={annuel ? "Ventes de l'année : tonnage par région" : 'Situation vente du mois : tonnage par région'} bordered={false} loading={loading}>
            <Table size="small" pagination={false} rowKey="region" dataSource={s?.tonnageParRegion ?? []}
              columns={[
                { title: 'Région', dataIndex: 'region' },
                { title: 'Tonnage', dataIndex: 'tonnage', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
                { title: 'P. unitaire', dataIndex: 'prixUnitaireMoyen', align: 'right', render: (v) => <Money value={v} /> },
                { title: 'CA', dataIndex: 'chiffreAffaires', align: 'right', render: (v) => <Money value={v} /> },
              ]}
              summary={(rows) => (
                <Table.Summary.Row>
                  <Table.Summary.Cell index={0}>Total</Table.Summary.Cell>
                  <Table.Summary.Cell index={1} align="right"><span className="num">{tonnes(sum([...rows], (r) => r.tonnage))}</span></Table.Summary.Cell>
                  <Table.Summary.Cell index={2} />
                  <Table.Summary.Cell index={3} align="right"><Money value={sum([...rows], (r) => r.chiffreAffaires)} /></Table.Summary.Cell>
                </Table.Summary.Row>
              )} />
          </Card>
        </Col>
        <Col xs={24} xl={15}>
          <Card title="État du transport" bordered={false} loading={loading}>
            <Table size="small" rowKey="numeroChargement" dataSource={s?.etatTransport ?? []} pagination={{ pageSize: 15 }}
              scroll={{ x: 'max-content' }}
              columns={[
                { title: "Date d'enlèvement", dataIndex: 'dateEnlevement', render: date },
                { title: 'Date de chargement', dataIndex: 'dateChargement', render: date },
                { title: 'N° BE', dataIndex: 'numeroEnlevement' },
                { title: 'N° BCH', dataIndex: 'numeroChargement' },
                { title: 'Numéro de plaque', dataIndex: 'plaque' },
                { title: 'Destination', dataIndex: 'destination' },
                { title: 'Quantité', dataIndex: 'quantite', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
                { title: 'Prix / t', dataIndex: 'prixTransportTonne', align: 'right', render: (v) => <Money value={v} /> },
                { title: 'Montant transport', dataIndex: 'montantTransport', align: 'right', render: (v) => <Money value={v} strong /> },
              ]}
              summary={() => (
                <Table.Summary.Row>
                  <Table.Summary.Cell index={0} colSpan={6}>Total transport</Table.Summary.Cell>
                  <Table.Summary.Cell index={6} align="right"><span className="num">{tonnes(sum([...(s?.etatTransport ?? [])], (r) => r.quantite))}</span></Table.Summary.Cell>
                  <Table.Summary.Cell index={7} />
                  <Table.Summary.Cell index={8} align="right"><Money value={s?.totalTransport} /></Table.Summary.Cell>
                </Table.Summary.Row>
              )} />
          </Card>
        </Col>
      </Row>

      <Card title={`Solde tampon — ${periode}`} bordered={false} style={{ marginTop: 16 }} loading={chargeTampon}
        extra={<Typography.Text type="secondary">Écart entre le prix livré et le prix standard fixé par l'État</Typography.Text>}>
        <Row gutter={[16, 16]} style={{ marginBottom: 16 }}>
          <Col xs={12} xl={5}><StatCard label="Solde au début" value={fcfa(tp?.soldeOuverture)} valueClass={tp && tp.soldeOuverture < 0 ? 'neg' : ''} /></Col>
          <Col xs={12} xl={5}><StatCard label="Surplus mis de côté" color="#2e9a7e" value={fcfa(tp?.surplus)} sub="Ventes au-dessus du prix standard" /></Col>
          <Col xs={12} xl={5}><StatCard label="Remises accordées" color="#d97706" value={fcfa(tp?.remises)} sub="Ventes sous le prix standard" /></Col>
          <Col xs={12} xl={5}><StatCard label="Solde à la fin" color={tp && tp.soldeFin < 0 ? '#d64545' : '#2e9a7e'} value={fcfa(tp?.soldeFin)} valueClass={tp && tp.soldeFin < 0 ? 'neg' : ''} /></Col>
          <Col xs={24} xl={4}><StatCard label="Solde à ce jour" color={tp && tp.soldeActuel < 0 ? '#d64545' : '#2e9a7e'} value={fcfa(tp?.soldeActuel)} valueClass={tp && tp.soldeActuel < 0 ? 'neg' : ''} /></Col>
        </Row>
        {tp && tp.sansPrix > 0 && (
          <Alert type="warning" showIcon style={{ marginBottom: 12 }}
            message={`${tp.sansPrix} bon(s) d'enlèvement sans prix standard en vigueur : non comptés dans le tampon`}
            action={<Link to="/ventes/prix-standard">Saisir le prix</Link>} />
        )}
        <Table<LigneTampon> size="small" rowKey="enlevementId" dataSource={tp?.lignes ?? []} pagination={{ pageSize: 15 }}
          scroll={{ x: 'max-content' }}
          columns={[
            { title: 'Date', dataIndex: 'date', render: date },
            { title: 'Bon', dataIndex: 'numero' },
            { title: 'Client', dataIndex: 'client' },
            { title: 'Région', dataIndex: 'region' },
            { title: 'Quantité', dataIndex: 'quantite', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
            { title: 'Prix livré / t', dataIndex: 'prixLivre', align: 'right', render: (v) => <Money value={v} /> },
            { title: 'Prix standard / t', dataIndex: 'prixStandard', align: 'right', render: (v) => v == null ? <Tag color="orange">non défini</Tag> : <Money value={v} /> },
            { title: 'Écart / t', dataIndex: 'ecartTonne', align: 'right', render: (v) => v == null ? '—' : <Money value={v} signed /> },
            { title: 'Écart total', dataIndex: 'ecart', align: 'right', render: (v) => <Money value={v} signed strong /> },
            { title: 'Solde tampon', dataIndex: 'soldeApres', align: 'right', render: (v) => <span className={v < 0 ? 'num neg' : 'num'}>{fcfa(v)}</span> },
          ]} />
      </Card>
    </div>
  );
}
