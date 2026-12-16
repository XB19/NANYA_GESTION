import { useMemo, useState } from 'react';
import {
  Alert, App, Button, Card, Checkbox, Col, Collapse, DatePicker, Descriptions, Empty, Popconfirm, Row, Segmented,
  Select, Space, Spin, Table, Tag, Typography, Upload,
} from 'antd';
import { ArrowRightOutlined, CheckCircleOutlined, CloudUploadOutlined, DeleteOutlined, FileExcelOutlined, ImportOutlined, WarningOutlined } from '@ant-design/icons';
import dayjs, { type Dayjs } from 'dayjs';
import PageHeader from '../../components/PageHeader';
import Money from '../../components/Money';
import { useApi, useOptions } from '../../hooks/useApi';
import { api, errorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import { date, fcfa } from '../../utils/format';
import { JOURNAL, opts } from '../../utils/labels';

type TypeImport = 'ECRITURES' | 'BALANCE';

type Role = 'date' | 'journal' | 'piece' | 'compte' | 'tiers' | 'libelle' | 'debit' | 'credit' | 'montant' | 'sens';
type Colonnes = Partial<Record<Role, number | null>>;

interface LigneSage { compte: string; libelle: string; debit: number; credit: number }
interface EcritureSage {
  ligneFichier: number; date: string; journal: string; piece: string; libelle: string;
  debit: number; credit: number; equilibree: boolean; lignes: LigneSage[];
}
interface JournalSage { code: string; nombreEcritures: number; suggestion: string }
interface CompteSage {
  numero: string; libelle?: string; nombreLignes: number; debit: number; credit: number;
  suggestion: string; suggestionLibelle?: string; creation: boolean;
}
interface ImportRow {
  id: number; nomFichier: string; type: TypeImport; nombreEcritures: number; nombreLignes: number;
  totalDebit: number; dateDebut?: string; dateFin?: string; comptesCrees: number; createdBy?: string; createdAt?: string;
}
interface Analyse {
  nomFichier: string; type: TypeImport; entetes: string[]; colonnes: Colonnes; lignesLues: number;
  lignesIgnorees: number; nombreEcritures: number; nombreLignes: number; nombreDesequilibrees: number;
  totalDebit: number; totalCredit: number; dateMin?: string; dateMax?: string; journaux: JournalSage[];
  comptes: CompteSage[]; apercu: EcritureSage[]; avertissements: string[]; ecrituresExistantesPeriode: number;
  dejaImporte?: ImportRow;
}

const ROLES: { role: Role; label: string; pour: TypeImport[] }[] = [
  { role: 'date', label: 'Date', pour: ['ECRITURES'] },
  { role: 'journal', label: 'Code journal', pour: ['ECRITURES'] },
  { role: 'piece', label: 'N° de pièce', pour: ['ECRITURES'] },
  { role: 'compte', label: 'N° de compte', pour: ['ECRITURES', 'BALANCE'] },
  { role: 'tiers', label: 'Compte tiers', pour: ['ECRITURES'] },
  { role: 'libelle', label: 'Libellé / intitulé', pour: ['ECRITURES', 'BALANCE'] },
  { role: 'debit', label: 'Débit', pour: ['ECRITURES', 'BALANCE'] },
  { role: 'credit', label: 'Crédit', pour: ['ECRITURES', 'BALANCE'] },
  { role: 'montant', label: 'Montant (si une seule colonne)', pour: ['ECRITURES', 'BALANCE'] },
  { role: 'sens', label: 'Sens D / C', pour: ['ECRITURES', 'BALANCE'] },
];

const ACCEPT = '.xlsx,.xls,.xlsm,.csv,.txt';

export default function ImportSage() {
  const { message } = App.useApp();
  const { can } = useAuth();
  const writable = can('compta');
  const plan = useOptions('comptes');
  const historique = useApi<ImportRow[]>('/compta/import-sage', undefined, []);

  const [fichier, setFichier] = useState<File | null>(null);
  const [analyse, setAnalyse] = useState<Analyse | null>(null);
  const [chargement, setChargement] = useState(false);
  const [envoi, setEnvoi] = useState(false);
  const [type, setType] = useState<TypeImport | undefined>();
  const [colonnes, setColonnes] = useState<Colonnes | null>(null);
  const [dateBalance, setDateBalance] = useState<Dayjs | null>(null);
  const [journaux, setJournaux] = useState<Record<string, string>>({});
  const [comptes, setComptes] = useState<Record<string, string>>({});
  const [ignorer, setIgnorer] = useState(false);

  const planNumeros = useMemo(() => new Set(plan.map((o) => o.value as string)), [plan]);

  const options = (extra?: { type?: TypeImport; colonnes?: Colonnes | null }) => ({
    type: extra && 'type' in extra ? extra.type : type,
    colonnes: extra && 'colonnes' in extra ? extra.colonnes : colonnes,
    dateBalance: dateBalance ? dateBalance.format('YYYY-MM-DD') : null,
    journaux, comptes, ignorerDesequilibrees: ignorer,
  });

  const formData = (f: File, o: object) => {
    const data = new FormData();
    data.append('fichier', f);
    data.append('options', new Blob([JSON.stringify(o)], { type: 'application/json' }));
    return data;
  };

  const analyser = async (f: File, extra?: { type?: TypeImport; colonnes?: Colonnes | null }, reset = false) => {
    setChargement(true);
    try {
      const o = reset ? { type: undefined, colonnes: null, journaux: {}, comptes: {} } : options(extra);
      const r = await api.post<Analyse>('/compta/import-sage/analyse', formData(f, o), { timeout: 120000 });
      const a = r.data;
      setAnalyse(a);
      setType(a.type);
      // Propositions du serveur, sans écraser les choix déjà faits
      setJournaux((prev) => Object.fromEntries(a.journaux.map((j) => [j.code, (!reset && prev[j.code]) || j.suggestion])));
      setComptes((prev) => Object.fromEntries(a.comptes.map((c) => [c.numero, (!reset && prev[c.numero]) || c.suggestion])));
      if (a.type === 'BALANCE' && (reset || !dateBalance)) setDateBalance(dayjs().startOf('year'));
    } catch (e) {
      message.error(errorMessage(e));
      if (reset) setAnalyse(null);
    } finally {
      setChargement(false);
    }
  };

  const choisirFichier = (f: File) => {
    setFichier(f);
    setType(undefined);
    setColonnes(null);
    setJournaux({});
    setComptes({});
    setIgnorer(false);
    setDateBalance(null);
    analyser(f, undefined, true);
    return false;
  };

  const changerType = (t: TypeImport) => {
    setType(t);
    setColonnes(null);
    if (fichier) analyser(fichier, { type: t, colonnes: null });
  };

  const changerColonne = (role: Role, index: number | null | undefined) => {
    const base: Colonnes = { ...(colonnes ?? analyse?.colonnes ?? {}) };
    base[role] = index ?? null;
    setColonnes(base);
    if (fichier) analyser(fichier, { colonnes: base });
  };

  const importer = async () => {
    if (!fichier || !analyse) return;
    setEnvoi(true);
    try {
      const r = await api.post<ImportRow>('/compta/import-sage', formData(fichier, options()), { timeout: 300000 });
      message.success(`${r.data.nombreEcritures} écriture(s) importée(s)${r.data.comptesCrees ? `, ${r.data.comptesCrees} compte(s) créé(s)` : ''}`);
      setFichier(null);
      setAnalyse(null);
      historique.reload();
    } catch (e) {
      message.error(errorMessage(e));
    } finally {
      setEnvoi(false);
    }
  };

  const annuler = async (row: ImportRow) => {
    try {
      await api.delete(`/compta/import-sage/${row.id}`);
      message.success('Import annulé : ses écritures ont été supprimées');
      historique.reload();
      if (fichier) analyser(fichier);
    } catch (e) {
      message.error(errorMessage(e));
    }
  };

  const aImporter = analyse ? analyse.nombreEcritures - analyse.nombreDesequilibrees : 0;
  const bloque = !analyse || !!analyse.dejaImporte || aImporter <= 0
    || (analyse.nombreDesequilibrees > 0 && !ignorer)
    || (analyse.type === 'BALANCE' && !dateBalance);
  const colonnesSuspectes = !!analyse && analyse.avertissements.some((a) => a.includes('colonne') || a.includes('Colonne') || a.includes('en-tête'));
  const entetes = (analyse?.entetes ?? []).map((h, i) => ({ value: i, label: `${String.fromCharCode(65 + (i % 26))}${i >= 26 ? Math.floor(i / 26) : ''} · ${h}` }));
  const comptesPlanOuNouveau = (c: CompteSage) => {
    const choisi = comptes[c.numero] ?? c.suggestion;
    const extra = [c.suggestion, choisi].filter((n, i, a) => n && !planNumeros.has(n) && a.indexOf(n) === i)
      .map((n) => ({ value: n, label: `${n} - nouveau compte : ${c.libelle || 'repris de Sage'}` }));
    return [...extra, ...plan];
  };

  return (
    <>
      <PageHeader
        title="Import Sage"
        subtitle="Reprendre dans NANYA un journal, un grand livre ou une balance exporté depuis Sage (Excel ou CSV)"
      />

      {writable && (
        <Card bordered={false} style={{ marginBottom: 16 }}>
          <Upload.Dragger accept={ACCEPT} showUploadList={false} beforeUpload={choisirFichier} disabled={chargement || envoi}>
            <p className="ant-upload-drag-icon"><CloudUploadOutlined /></p>
            <p className="ant-upload-text">
              {fichier ? <><FileExcelOutlined /> {fichier.name} — cliquez ou déposez un autre fichier pour le remplacer</> : 'Cliquez ou déposez ici le fichier exporté depuis Sage'}
            </p>
            <p className="ant-upload-hint">
              Excel (.xlsx, .xls) ou texte (.csv, .txt). Dans Sage : ouvrez l'état (Journal, Grand livre ou Balance) puis
              « Exporter » au format Excel ou texte. Les PDF ne sont pas acceptés.
            </p>
          </Upload.Dragger>
        </Card>
      )}

      {chargement && !analyse && <Card bordered={false} style={{ textAlign: 'center', marginBottom: 16 }}><Spin tip="Analyse du fichier..." /></Card>}

      {analyse && (
        <Spin spinning={chargement}>
          <Card bordered={false} style={{ marginBottom: 16 }} title={<Space><span>Analyse de « {analyse.nomFichier} »</span></Space>}
            extra={
              <Segmented<TypeImport> value={analyse.type} onChange={changerType}
                options={[{ value: 'ECRITURES', label: 'Écritures (journal, grand livre)' }, { value: 'BALANCE', label: 'Balance (à-nouveaux)' }]} />
            }>
            <Descriptions size="small" column={{ xs: 1, md: 2, xl: 4 }}>
              <Descriptions.Item label="Lignes lues">{analyse.lignesLues} ({analyse.lignesIgnorees} ignorées : titres, totaux...)</Descriptions.Item>
              <Descriptions.Item label="Écritures">{analyse.nombreEcritures} ({analyse.nombreLignes} lignes)</Descriptions.Item>
              <Descriptions.Item label="Total débit"><span className="num">{fcfa(analyse.totalDebit)}</span></Descriptions.Item>
              <Descriptions.Item label="Total crédit"><span className="num">{fcfa(analyse.totalCredit)}</span></Descriptions.Item>
              {analyse.type === 'ECRITURES' && analyse.dateMin && (
                <Descriptions.Item label="Période">{date(analyse.dateMin)} au {date(analyse.dateMax)}</Descriptions.Item>
              )}
              <Descriptions.Item label="Déséquilibrées">
                {analyse.nombreDesequilibrees ? <Tag color="red">{analyse.nombreDesequilibrees}</Tag> : <Tag color="green">Aucune</Tag>}
              </Descriptions.Item>
            </Descriptions>

            {analyse.avertissements.map((a) => <Alert key={a} type="warning" showIcon message={a} style={{ marginTop: 8 }} />)}

            {analyse.type === 'BALANCE' && (
              <Space style={{ marginTop: 16 }}>
                <span>Date des à-nouveaux :</span>
                <DatePicker format="DD/MM/YYYY" value={dateBalance} onChange={setDateBalance} />
                <Typography.Text type="secondary">Les soldes de la balance sont repris en une écriture d'ouverture à cette date.</Typography.Text>
              </Space>
            )}

            <Collapse style={{ marginTop: 16 }} defaultActiveKey={colonnesSuspectes ? ['col'] : []} items={[{
              key: 'col',
              label: 'Colonnes reconnues dans le fichier',
              children: (
                <Row gutter={[16, 8]}>
                  {ROLES.filter((r) => r.pour.includes(analyse.type)).map((r) => (
                    <Col key={r.role} xs={24} md={12} xl={8}>
                      <div style={{ fontSize: 12, color: '#64748b' }}>{r.label}</div>
                      <Select allowClear style={{ width: '100%' }} placeholder="Absente" options={entetes}
                        value={(colonnes ?? analyse.colonnes)[r.role] ?? undefined}
                        onChange={(v) => changerColonne(r.role, v)} />
                    </Col>
                  ))}
                </Row>
              ),
            }]} />
          </Card>

          <Row gutter={16}>
            <Col xs={24} xl={9}>
              <Card bordered={false} title={<>Journaux Sage <ArrowRightOutlined style={{ fontSize: 12, margin: '0 6px', color: '#94a3b8' }} /> journaux NANYA</>} style={{ marginBottom: 16 }}>
                <Table<JournalSage> rowKey="code" size="small" pagination={false} dataSource={analyse.journaux}
                  columns={[
                    { title: 'Code Sage', dataIndex: 'code', render: (c) => c ? <Tag>{c}</Tag> : <Typography.Text type="secondary">(sans code)</Typography.Text> },
                    { title: 'Écritures', dataIndex: 'nombreEcritures', align: 'right' },
                    {
                      title: 'Journal NANYA', key: 'j', width: 190,
                      render: (_, j) => (
                        <Select style={{ width: '100%' }} options={opts(JOURNAL)} value={journaux[j.code] ?? j.suggestion}
                          onChange={(v) => setJournaux({ ...journaux, [j.code]: v })} />
                      ),
                    },
                  ]} />
              </Card>
            </Col>
            <Col xs={24} xl={15}>
              <Card bordered={false} style={{ marginBottom: 16 }}
                title={<>Comptes Sage <ArrowRightOutlined style={{ fontSize: 12, margin: '0 6px', color: '#94a3b8' }} /> plan comptable NANYA</>}
                extra={<Typography.Text type="secondary">{analyse.comptes.filter((c) => !planNumeros.has(comptes[c.numero] ?? c.suggestion)).length} compte(s) à créer</Typography.Text>}>
                <Table<CompteSage> rowKey="numero" size="small" dataSource={analyse.comptes}
                  pagination={{ pageSize: 10, showSizeChanger: false }} scroll={{ x: 'max-content' }}
                  columns={[
                    { title: 'Compte Sage', dataIndex: 'numero', render: (n, c) => <div><strong>{n}</strong>{c.libelle && <div style={{ fontSize: 12, color: '#64748b' }}>{c.libelle}</div>}</div> },
                    { title: 'Lignes', dataIndex: 'nombreLignes', align: 'right' },
                    { title: 'Débit', dataIndex: 'debit', align: 'right', render: (v) => <Money value={v} /> },
                    { title: 'Crédit', dataIndex: 'credit', align: 'right', render: (v) => <Money value={v} /> },
                    {
                      title: 'Compte NANYA', key: 'n', width: 320,
                      render: (_, c) => {
                        const choisi = comptes[c.numero] ?? c.suggestion;
                        return (
                          <Space.Compact style={{ width: '100%' }}>
                            <Select showSearch optionFilterProp="label" style={{ width: '100%' }} value={choisi}
                              options={comptesPlanOuNouveau(c)} onChange={(v) => setComptes({ ...comptes, [c.numero]: v })} />
                            {!planNumeros.has(choisi) && <Tag color="gold" style={{ marginLeft: 6, alignSelf: 'center' }}>créé</Tag>}
                          </Space.Compact>
                        );
                      },
                    },
                  ]} />
              </Card>
            </Col>
          </Row>

          <Card bordered={false} style={{ marginBottom: 16 }}
            title={`Aperçu${analyse.nombreEcritures > analyse.apercu.length ? ` (${analyse.apercu.length} premières écritures, déséquilibrées en tête)` : ''}`}>
            <Table<EcritureSage> rowKey={(e) => `${e.ligneFichier}-${e.journal}-${e.piece}`} size="small" dataSource={analyse.apercu}
              pagination={{ pageSize: 10, showSizeChanger: false }} scroll={{ x: 'max-content' }}
              locale={{ emptyText: <Empty description="Aucune écriture reconnue : vérifiez les colonnes ci-dessus" /> }}
              expandable={{
                expandedRowRender: (e) => (
                  <Table<LigneSage> rowKey={(l, i) => `${l.compte}-${i}`} size="small" pagination={false} dataSource={e.lignes}
                    columns={[
                      { title: 'Compte Sage', dataIndex: 'compte' },
                      { title: 'Compte NANYA', key: 'n', render: (_, l) => comptes[l.compte] ?? '' },
                      { title: 'Libellé', dataIndex: 'libelle' },
                      { title: 'Débit', dataIndex: 'debit', align: 'right', render: (v) => (v ? <Money value={v} /> : '') },
                      { title: 'Crédit', dataIndex: 'credit', align: 'right', render: (v) => (v ? <Money value={v} /> : '') },
                    ]} />
                ),
              }}
              columns={[
                { title: 'Ligne', dataIndex: 'ligneFichier', width: 70 },
                { title: 'Date', dataIndex: 'date', render: (d) => (analyse.type === 'BALANCE' && dateBalance ? dateBalance.format('DD/MM/YYYY') : date(d)) },
                { title: 'Journal', dataIndex: 'journal', render: (j) => <Space size={4}>{j && <Tag>{j}</Tag>}<span>{JOURNAL[journaux[j] ?? ''] ?? ''}</span></Space> },
                { title: 'Pièce', dataIndex: 'piece' },
                { title: 'Libellé', dataIndex: 'libelle', ellipsis: true },
                { title: 'Débit', dataIndex: 'debit', align: 'right', render: (v) => <Money value={v} /> },
                { title: 'Crédit', dataIndex: 'credit', align: 'right', render: (v) => <Money value={v} /> },
                {
                  title: '', dataIndex: 'equilibree', align: 'center',
                  render: (ok) => ok ? <CheckCircleOutlined style={{ color: '#2e9a7e' }} /> : <Tag color="red" icon={<WarningOutlined />}>Déséquilibrée</Tag>,
                },
              ]} />

            <Space style={{ marginTop: 16, width: '100%', justifyContent: 'flex-end' }} wrap>
              {analyse.nombreDesequilibrees > 0 && (
                <Checkbox checked={ignorer} onChange={(e) => setIgnorer(e.target.checked)}>
                  Importer seulement les {aImporter} écriture(s) équilibrée(s)
                </Checkbox>
              )}
              <Popconfirm
                title={`Importer ${aImporter} écriture(s) dans la comptabilité ?`}
                description={analyse.ecrituresExistantesPeriode > 0
                  ? 'Attention : NANYA contient déjà des écritures sur cette période (risque de doublon).'
                  : 'Vous pourrez annuler cet import depuis l\'historique.'}
                okText="Importer" cancelText="Annuler" onConfirm={importer} disabled={bloque}>
                <Button type="primary" icon={<ImportOutlined />} loading={envoi} disabled={bloque}>
                  Importer {aImporter > 0 ? aImporter : ''} écriture(s)
                </Button>
              </Popconfirm>
            </Space>
          </Card>
        </Spin>
      )}

      <Card bordered={false} title="Historique des imports">
        <Table<ImportRow> rowKey="id" size="middle" loading={historique.loading} dataSource={historique.data ?? []}
          pagination={{ pageSize: 10 }} scroll={{ x: 'max-content' }}
          columns={[
            { title: 'Importé le', dataIndex: 'createdAt', render: (d) => (d ? dayjs(d).format('DD/MM/YYYY HH:mm') : '') },
            { title: 'Par', dataIndex: 'createdBy' },
            { title: 'Fichier', dataIndex: 'nomFichier', render: (n) => <strong>{n}</strong> },
            { title: 'Type', dataIndex: 'type', render: (t) => (t === 'BALANCE' ? <Tag color="purple">Balance</Tag> : <Tag color="blue">Écritures</Tag>) },
            { title: 'Période', key: 'p', render: (_, r) => (r.dateDebut ? (r.dateDebut === r.dateFin ? date(r.dateDebut) : `${date(r.dateDebut)} au ${date(r.dateFin)}`) : '') },
            { title: 'Écritures', dataIndex: 'nombreEcritures', align: 'right' },
            { title: 'Lignes', dataIndex: 'nombreLignes', align: 'right' },
            { title: 'Total', dataIndex: 'totalDebit', align: 'right', render: (v) => <Money value={v} /> },
            { title: 'Comptes créés', dataIndex: 'comptesCrees', align: 'right' },
            ...(writable ? [{
              title: '', key: 'a', align: 'right' as const,
              render: (_: unknown, r: ImportRow) => (
                <Popconfirm title="Annuler cet import ?" description="Toutes ses écritures seront supprimées de la comptabilité."
                  okText="Annuler l'import" okButtonProps={{ danger: true }} cancelText="Non" onConfirm={() => annuler(r)}>
                  <Button type="text" danger icon={<DeleteOutlined />}>Annuler</Button>
                </Popconfirm>
              ),
            }] : []),
          ]} />
      </Card>
    </>
  );
}
