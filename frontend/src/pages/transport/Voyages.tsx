import { Button, Card, Col, DatePicker, Divider, Form, Input, InputNumber, Row, Select, Space, Switch, Table, Tag, Tooltip, Typography, type FormInstance } from 'antd';
import TiersSelect, { tiersRequest } from '../../components/TiersSelect';
import { ArrowRightOutlined, DeleteOutlined, PaperClipOutlined, PlusOutlined, WarningOutlined } from '@ant-design/icons';
import dayjs from 'dayjs';
import CrudPage from '../../components/CrudPage';
import { JustificatifInput } from '../../components/Justificatif';

import Money from '../../components/Money';
import StatCard from '../../components/StatCard';
import { useOptions } from '../../hooks/useApi';
import type { ChargeType, TypeVoyage, Voyage } from '../../api/types';
import { date, fcfa, sum, tonnes } from '../../utils/format';
import { CHARGE, CHARGES_PAR_TYPE, PORTEE, STATUT_VOYAGE, TYPE_VOYAGE, TYPE_VOYAGE_COLOR, opts } from '../../utils/labels';

const LIBELLE_DATES: Record<TypeVoyage, [string, string]> = {
  CIMENT: ['Date aller', 'Date retour'],
  MARCHANDISE_RETOUR: ['Date du chargement', 'Date du déchargement'],
  OUAGA_NIAMEY: ['Date aller', 'Date retour'],
};

const money = { style: { width: '100%' }, min: 0, step: 1000, formatter: (v?: string | number) => `${v ?? ''}`.replace(/\B(?=(\d{3})+(?!\d))/g, ' '), parser: (v?: string) => Number((v ?? '').replace(/\s/g, '')) } as const;

function VoyageForm({ form }: { form: FormInstance }) {
  const camions = useOptions('camions');
  const chauffeurs = useOptions('chauffeurs');
  const clients = useOptions('clients');
  const intermediaires = useOptions('intermediaires');
  const type: TypeVoyage = Form.useWatch('type', form) ?? 'CIMENT';
  const recettes = Form.useWatch('recettes', form) ?? [];
  const charges = Form.useWatch('charges', form) ?? [];
  const recusComplets = Form.useWatch('recusComplets', form);

  const totalR = sum(recettes, (r: { quantite?: number; prixUnitaire?: number }) => (r?.quantite ?? 0) * (r?.prixUnitaire ?? 0));
  const totalC = sum(charges, (c: { montant?: number }) => c?.montant);
  const [lDep, lRet] = LIBELLE_DATES[type];

  const onTypeChange = (t: TypeVoyage) => {
    const current: { montant?: number }[] = form.getFieldValue('charges') ?? [];
    if (!current.some((c) => c?.montant)) {
      form.setFieldValue('charges', CHARGES_PAR_TYPE[t].map((ct) => ({ type: ct, montant: null })));
    }
    form.setFieldValue('portee', t === 'OUAGA_NIAMEY' ? 'INTER' : 'LOCAL');
  };

  const onCamionChange = (id: number) => {
    const c = camions.find((o) => o.value === id);
    const nom = c?.raw.chauffeurAttitre as string | undefined;
    if (nom && !form.getFieldValue('chauffeurId')) {
      const ch = chauffeurs.find((o) => (o.raw.nomComplet as string) === nom);
      if (ch) form.setFieldValue('chauffeurId', ch.value);
    }
  };

  return (
    <>
      <Row gutter={16}>
        <Col span={8}>
          <Form.Item name="type" label="Activité" rules={[{ required: true }]}>
            <Select options={opts(TYPE_VOYAGE)} onChange={onTypeChange} />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="portee" label="Tour" rules={[{ required: true }]}>
            <Select options={opts(PORTEE)} />
          </Form.Item>
        </Col>
        <Col span={8}>
          <Form.Item name="statut" label="Statut">
            <Select options={Object.entries(STATUT_VOYAGE).map(([value, s]) => ({ value, label: s.label }))} />
          </Form.Item>
        </Col>
        <Col span={12}>
          <Form.Item name="camionId" label="Plaque du camion" rules={[{ required: true, message: 'Choisissez le camion' }]}>
            <Select showSearch optionFilterProp="label" options={camions} onChange={onCamionChange} placeholder="Choisir..." />
          </Form.Item>
        </Col>
        <Col span={12}>
          <Form.Item name="chauffeurId" label="Chauffeur">
            <Select showSearch allowClear optionFilterProp="label" options={chauffeurs} placeholder="Choisir..." />
          </Form.Item>
        </Col>
        <Col span={6}>
          <Form.Item name="dateDepart" label={lDep} rules={[{ required: true }]}>
            <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
          </Form.Item>
        </Col>
        <Col span={6}>
          <Form.Item name="dateRetour" label={lRet}>
            <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
          </Form.Item>
        </Col>
        <Col span={6}>
          <Form.Item name="lieuChargement" label={type === 'MARCHANDISE_RETOUR' ? 'Lieu du chargement' : 'Usine / lieu de chargement'}>
            <Input />
          </Form.Item>
        </Col>
        <Col span={6}>
          <Form.Item name="lieuDechargement" label={type === 'MARCHANDISE_RETOUR' ? 'Lieu du déchargement' : 'Lieu de déchargement'}>
            <Input />
          </Form.Item>
        </Col>
        <Col span={12}>
          <Form.Item name="clientId" label="Client">
            <TiersSelect options={clients} />
          </Form.Item>
        </Col>
        <Col span={12}>
          <Form.Item name="intermediaireId" label="Intermédiaire">
            <TiersSelect options={intermediaires} />
          </Form.Item>
        </Col>
      </Row>

      <Row gutter={24}>
        <Col span={13}>
          <Divider orientation="left" orientationMargin={0}>Chiffre d'affaires {TYPE_VOYAGE[type].toLowerCase()}</Divider>
          <Form.List name="recettes">
            {(fields, { add, remove }) => (
              <>
                {fields.map((f) => {
                  const r = recettes[f.name] ?? {};
                  return (
                    <Space key={f.key} align="start" style={{ display: 'flex' }}>
                      <Form.Item name={[f.name, 'designation']} style={{ width: 150 }}><Input placeholder="Désignation" /></Form.Item>
                      <Form.Item name={[f.name, 'quantite']} rules={[{ required: true, message: 'Qté' }]} style={{ width: 95 }}>
                        <InputNumber min={0} placeholder="Qté (t)" style={{ width: '100%' }} />
                      </Form.Item>
                      <Form.Item name={[f.name, 'prixUnitaire']} rules={[{ required: true, message: 'Prix' }]} style={{ width: 120 }}>
                        <InputNumber {...money} placeholder="Prix unit." />
                      </Form.Item>
                      <div style={{ width: 110, paddingTop: 5, textAlign: 'right' }} className="num">
                        {fcfa((r.quantite ?? 0) * (r.prixUnitaire ?? 0))}
                      </div>
                      <Button type="text" danger icon={<DeleteOutlined />} onClick={() => remove(f.name)} />
                    </Space>
                  );
                })}
                <Button type="dashed" block icon={<PlusOutlined />} onClick={() => add({ quantite: null, prixUnitaire: null })}>
                  Ajouter une ligne
                </Button>
              </>
            )}
          </Form.List>
          <div style={{ textAlign: 'right', marginTop: 8 }}>Total : <strong className="num">{fcfa(totalR)}</strong></div>
        </Col>
        <Col span={11}>
          <Divider orientation="left" orientationMargin={0}>Charges {TYPE_VOYAGE[type].toLowerCase()}</Divider>
          <Form.List name="charges">
            {(fields, { add, remove }) => (
              <>
                {fields.map((f) => (
                  <Space key={f.key} align="start" style={{ display: 'flex' }}>
                    <Form.Item name={[f.name, 'type']} rules={[{ required: true }]} style={{ width: 160 }}>
                      <Select options={opts(CHARGE)} />
                    </Form.Item>
                    <Form.Item name={[f.name, 'montant']} style={{ width: 120 }}>
                      <InputNumber {...money} placeholder="Montant" />
                    </Form.Item>
                    <Form.Item name={[f.name, 'justificatif']}>
                      <JustificatifInput compact />
                    </Form.Item>
                    <Button type="text" danger icon={<DeleteOutlined />} onClick={() => remove(f.name)} />
                  </Space>
                ))}
                <Button type="dashed" block icon={<PlusOutlined />} onClick={() => add({ type: 'AUTRE' as ChargeType })}>
                  Ajouter une charge
                </Button>
              </>
            )}
          </Form.List>
          <div style={{ textAlign: 'right', marginTop: 8 }}>Total : <strong className="num">{fcfa(totalC)}</strong></div>
        </Col>
      </Row>

      <Card size="small" style={{ background: '#f8fafc', marginTop: 16 }}>
        <Space size="large">
          <span>Marge du voyage : <strong className={`num ${totalR - totalC < 0 ? 'neg' : 'pos'}`}>{fcfa(totalR - totalC)}</strong></span>
          <Typography.Text type="secondary">Les charges sont enregistrées en sortie de caisse et les recettes en créance client (411/706).</Typography.Text>
        </Space>
      </Card>

      <Row gutter={16} style={{ marginTop: 16 }}>
        <Col span={8}>
          <Form.Item name="recusComplets" label="Tous les reçus sont revenus ?" valuePropName="checked">
            <Switch checkedChildren="Oui" unCheckedChildren="Non" />
          </Form.Item>
        </Col>
        <Col span={16}>
          {!recusComplets && (
            <Form.Item name="recusManquants" label="Si non, lesquels ?">
              <Input placeholder="Ex. : reçu péage Kara, ticket DSR..." />
            </Form.Item>
          )}
        </Col>
        <Col span={24}>
          <Form.Item name="observations" label="Observations">
            <Input.TextArea rows={2} />
          </Form.Item>
        </Col>
      </Row>
    </>
  );
}

export default function Voyages() {
  return (
    <CrudPage<Voyage>
      title="Voyages"
      subtitle="Transport de marchandises : ciment, marchandises retour, Ouaga / Niamey"
      endpoint="/transport/voyages"
      module="transport"
      entityLabel="voyage"
      periodic
      modalWidth={1100}
      dateFields={['dateDepart', 'dateRetour']}
      defaults={() => ({
        type: 'CIMENT', portee: 'LOCAL', statut: 'EN_COURS', dateDepart: dayjs(), recusComplets: false,
        recettes: [{ designation: 'Transport ciment', quantite: null, prixUnitaire: null }],
        charges: CHARGES_PAR_TYPE.CIMENT.map((t) => ({ type: t, montant: null })),
      })}
      toForm={(v) => ({
        ...v,
        camionId: v.camion?.id, chauffeurId: v.chauffeur?.id, clientId: v.client?.id, intermediaireId: v.intermediaire?.id,
      })}
      toRequest={(v) => ({ ...tiersRequest(tiersRequest(v, 'clientId', 'clientNom'), 'intermediaireId', 'intermediaireNom'), recusComplets: !!v.recusComplets, recettes: v.recettes ?? [], charges: (v.charges ?? []).filter((c: { montant?: number }) => c?.montant) })}
      searchText={(v) => `${v.reference} ${v.camion?.label} ${v.chauffeur?.label ?? ''} ${v.client?.label ?? ''} ${v.lieuChargement ?? ''} ${v.lieuDechargement ?? ''}`}
      form={(form) => <VoyageForm form={form} />}
      summary={(rows) => (
        <Row gutter={[16, 16]} style={{ marginBottom: 16 }}>
          <Col xs={12} lg={6}><StatCard label="Voyages" value={rows.length} sub={`${rows.filter((r) => r.portee === 'LOCAL').length} local · ${rows.filter((r) => r.portee === 'INTER').length} inter`} /></Col>
          <Col xs={12} lg={6}><StatCard label="Recettes" value={fcfa(sum(rows, (r) => r.totalRecettes))} sub={tonnes(sum(rows, (r) => r.tonnage))} /></Col>
          <Col xs={12} lg={6}><StatCard label="Charges" color="#d64545" value={fcfa(sum(rows, (r) => r.totalCharges))} /></Col>
          <Col xs={12} lg={6}><StatCard label="Marge" color="#2e9a7e" value={fcfa(sum(rows, (r) => r.marge))} /></Col>
        </Row>
      )}
      csv={[
        { title: 'Référence', value: (r) => r.reference },
        { title: 'Activité', value: (r) => TYPE_VOYAGE[r.type] },
        { title: 'Tour', value: (r) => PORTEE[r.portee] },
        { title: 'Camion', value: (r) => r.camion?.label },
        { title: 'Chauffeur', value: (r) => r.chauffeur?.label },
        { title: 'Départ', value: (r) => date(r.dateDepart) },
        { title: 'Retour', value: (r) => date(r.dateRetour) },
        { title: 'Chargement', value: (r) => r.lieuChargement },
        { title: 'Déchargement', value: (r) => r.lieuDechargement },
        { title: 'Client', value: (r) => r.client?.label },
        { title: 'Tonnage', value: (r) => r.tonnage },
        { title: 'Recettes', value: (r) => r.totalRecettes },
        { title: 'Charges', value: (r) => r.totalCharges },
        { title: 'Marge', value: (r) => r.marge },
        { title: 'Reçus revenus', value: (r) => (r.recusComplets ? 'Oui' : 'Non') },
        { title: 'Reçus manquants', value: (r) => r.recusManquants },
      ]}
      columns={[
        {
          title: 'Référence', dataIndex: 'reference',
          render: (v, r) => (
            <div>
              <strong>{v}</strong>
              <div><Tag color={STATUT_VOYAGE[r.statut].color} style={{ marginTop: 2, fontSize: 11 }}>{STATUT_VOYAGE[r.statut].label}</Tag></div>
            </div>
          ),
        },
        {
          title: 'Activité', dataIndex: 'type',
          filters: Object.entries(TYPE_VOYAGE).map(([value, text]) => ({ value, text })),
          onFilter: (val, r) => r.type === val,
          render: (t: TypeVoyage, r) => (
            <div>
              <Tag color={TYPE_VOYAGE_COLOR[t]} style={{ marginInlineEnd: 0 }}>{TYPE_VOYAGE[t]}</Tag>
              <div style={{ fontSize: 12, color: '#64748b' }}>{PORTEE[r.portee]}</div>
            </div>
          ),
        },
        {
          title: 'Camion / chauffeur', key: 'camion',
          render: (_, r) => (
            <div>
              <div>{r.camion.label.split(' / ')[0]}</div>
              <div style={{ fontSize: 12, color: '#64748b' }}>{r.chauffeur?.label ?? '—'}</div>
            </div>
          ),
        },
        { title: 'Départ', dataIndex: 'dateDepart', render: date, sorter: (a, b) => a.dateDepart.localeCompare(b.dateDepart) },
        {
          title: 'Trajet', key: 'trajet', width: 190, ellipsis: true,
          render: (_, r) => <>{r.lieuChargement ?? '?'} <ArrowRightOutlined style={{ fontSize: 11, margin: '0 4px', color: '#94a3b8' }} /> {r.lieuDechargement ?? '?'}</>,
        },
        { title: 'Tonnage', dataIndex: 'tonnage', align: 'right', render: (v) => <span className="num">{tonnes(v)}</span> },
        { title: 'Recettes', dataIndex: 'totalRecettes', align: 'right', render: (v) => <Money value={v} />, sorter: (a, b) => a.totalRecettes - b.totalRecettes },
        { title: 'Charges', dataIndex: 'totalCharges', align: 'right', render: (v) => <Money value={v} /> },
        { title: 'Marge', dataIndex: 'marge', align: 'right', render: (v) => <Money value={v} signed strong />, sorter: (a, b) => a.marge - b.marge },
        {
          title: 'Reçus', dataIndex: 'recusComplets', align: 'center',
          filters: [{ value: true, text: 'Revenus' }, { value: false, text: 'Manquants' }],
          onFilter: (val, r) => r.recusComplets === val,
          render: (ok, r) => {
            const joints = r.charges.filter((c) => c.justificatif).length;
            return (
              <Space size={4}>
                {ok ? <Tag color="green" style={{ marginInlineEnd: 0 }}>OK</Tag> : (
                  <Tooltip title={`Reçus manquants : ${r.recusManquants || 'non précisé'}`}><Tag color="orange" icon={<WarningOutlined />} style={{ marginInlineEnd: 0 }} /></Tooltip>
                )}
                {r.charges.length > 0 && (
                  <Tooltip title="Charges avec reçu joint"><span style={{ fontSize: 12, color: '#64748b' }}><PaperClipOutlined /> {joints}/{r.charges.length}</span></Tooltip>
                )}
              </Space>
            );
          },
        },
      ]}
      tableSummary={(rows) => (
        <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={5}>Total</Table.Summary.Cell>
          <Table.Summary.Cell index={5} align="right"><span className="num">{tonnes(sum([...rows], (r) => r.tonnage))}</span></Table.Summary.Cell>
          <Table.Summary.Cell index={6} align="right"><Money value={sum([...rows], (r) => r.totalRecettes)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={7} align="right"><Money value={sum([...rows], (r) => r.totalCharges)} /></Table.Summary.Cell>
          <Table.Summary.Cell index={8} align="right"><Money value={sum([...rows], (r) => r.marge)} signed /></Table.Summary.Cell>
          <Table.Summary.Cell index={9} colSpan={2} />
        </Table.Summary.Row>
      )}
    />
  );
}
