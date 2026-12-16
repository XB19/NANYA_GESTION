import { useState, type ReactNode } from 'react';
import { Select, Tag } from 'antd';
import { PlusCircleOutlined } from '@ant-design/icons';

interface Opt { value: number | string; label: string; raw?: Record<string, unknown> }

interface Props {
  value?: number | string | null;
  onChange?: (v: number | string | undefined) => void;
  options: Opt[];
  placeholder?: string;
  allowClear?: boolean;
}

/**
 * Liste des clients ou des intermédiaires où l'on peut aussi taper un nom absent de la liste.
 * Un nom nouveau reste une chaîne dans le formulaire ; il est enregistré par le serveur au moment
 * de l'enregistrement (voir {@link tiersRequest}).
 */
export default function TiersSelect({ value, onChange, options, placeholder, allowClear = true }: Props) {
  const [search, setSearch] = useState('');
  const t = search.trim().replace(/\s+/g, ' ');
  const nouveau = typeof value === 'string' && value ? value : null;
  const existe = !!t && options.some((o) => o.label.toLowerCase() === t.toLowerCase());

  const opts: { value: number | string; label: ReactNode; nom: string }[] =
    options.map((o) => ({ value: o.value, label: o.label, nom: o.label }));
  if (nouveau) {
    opts.unshift({ value: nouveau, nom: nouveau, label: <>{nouveau} <Tag color="blue" style={{ marginLeft: 6 }}>nouveau</Tag></> });
  }
  if (t && !existe && t !== nouveau) {
    opts.push({
      value: t, nom: t,
      label: <span style={{ color: '#1677ff' }}><PlusCircleOutlined style={{ marginRight: 6 }} />Ajouter « {t} »</span>,
    });
  }

  return (
    <Select
      showSearch
      allowClear={allowClear}
      placeholder={placeholder ?? 'Choisir ou taper un nouveau nom'}
      value={value ?? undefined}
      searchValue={search}
      onSearch={setSearch}
      filterOption={(input, o) => typeof o?.value === 'string'
        || String(o?.nom ?? '').toLowerCase().includes(input.trim().toLowerCase())}
      onChange={(v) => { setSearch(''); onChange?.(v); }}
      onBlur={() => setSearch('')}
      notFoundContent={null}
      options={opts}
    />
  );
}

/** Sépare id existant / nom nouveau : { clientId: 'Dupont' } devient { clientId: null, clientNom: 'Dupont' }. */
export function tiersRequest<T extends Record<string, unknown>>(v: T, idField: string, nomField: string): T {
  const val = v[idField];
  if (typeof val === 'string') return { ...v, [idField]: null, [nomField]: val };
  return { ...v, [nomField]: null };
}
