import { useEffect, useState, type ReactNode } from 'react';
import { App, Button, Modal, Space, Spin, Tooltip, Typography, Upload } from 'antd';
import { CloseOutlined, DownloadOutlined, FileDoneOutlined, PaperClipOutlined } from '@ant-design/icons';
import { api, errorMessage } from '../api/client';
import type { JustificatifRef } from '../api/types';

const ACCEPT = '.pdf,.jpg,.jpeg,.png,.webp,.gif';
const TAILLE_MAX = 10 * 1024 * 1024;
/** Plus grand côté d'une photo après réduction : largement suffisant pour lire un reçu. */
const COTE_MAX = 1600;
const QUALITE_JPEG = 0.8;

/**
 * Réduit une photo (JPG, PNG, WEBP) avant l'envoi : une photo de téléphone de 3 à 5 Mo
 * passe à quelques centaines de Ko. Les PDF et GIF sont envoyés tels quels, et le fichier
 * d'origine est gardé si la compression n'apporte rien ou échoue.
 */
async function compresser(file: File): Promise<File> {
  if (!/^image\/(jpeg|png|webp)$/.test(file.type)) return file;
  try {
    const bmp = await createImageBitmap(file, { imageOrientation: 'from-image' });
    const ratio = Math.min(1, COTE_MAX / Math.max(bmp.width, bmp.height));
    const w = Math.max(1, Math.round(bmp.width * ratio));
    const h = Math.max(1, Math.round(bmp.height * ratio));
    const canvas = document.createElement('canvas');
    canvas.width = w;
    canvas.height = h;
    const ctx = canvas.getContext('2d');
    if (!ctx) return file;
    ctx.fillStyle = '#fff'; // fond blanc pour les PNG transparents
    ctx.fillRect(0, 0, w, h);
    ctx.drawImage(bmp, 0, 0, w, h);
    bmp.close();
    const blob = await new Promise<Blob | null>((ok) => canvas.toBlob(ok, 'image/jpeg', QUALITE_JPEG));
    if (!blob || blob.size >= file.size) return file;
    return new File([blob], `${file.name.replace(/\.[^.]+$/, '')}.jpg`, { type: 'image/jpeg' });
  } catch {
    return file;
  }
}

/** Aperçu d'un justificatif (photo affichée, PDF intégré) avec téléchargement. */
function Apercu({ justif, open, onClose }: { justif: JustificatifRef; open: boolean; onClose: () => void }) {
  const [url, setUrl] = useState<string | null>(null);
  const [type, setType] = useState('');
  const [erreur, setErreur] = useState<string | null>(null);

  useEffect(() => {
    if (!open) return undefined;
    let objectUrl: string | null = null;
    let annule = false;
    setUrl(null);
    setErreur(null);
    api.get(`/justificatifs/${justif.id}`, { responseType: 'blob', timeout: 60000 })
      .then((r) => {
        if (annule) return;
        const blob = r.data as Blob;
        objectUrl = URL.createObjectURL(blob);
        setType(blob.type);
        setUrl(objectUrl);
      })
      .catch(async (e) => {
        if (annule) return;
        // Réponse d'erreur reçue comme un fichier : on relit le message du serveur.
        const data = e?.response?.data;
        if (data instanceof Blob) {
          try {
            const corps = JSON.parse(await data.text());
            if (corps?.message) {
              setErreur(corps.message);
              return;
            }
          } catch {
            /* message non lisible */
          }
        }
        setErreur(errorMessage(e));
      });
    return () => {
      annule = true;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [open, justif.id]);

  return (
    <Modal
      title={justif.nom}
      open={open}
      onCancel={onClose}
      width={900}
      destroyOnClose
      footer={
        <Space>
          {url && (
            <a href={url} download={justif.nom}>
              <Button icon={<DownloadOutlined />}>Télécharger</Button>
            </a>
          )}
          <Button type="primary" onClick={onClose}>Fermer</Button>
        </Space>
      }
    >
      <div style={{ minHeight: 300, display: 'flex', alignItems: 'center', justifyContent: 'center', background: '#f8fafc' }}>
        {erreur && <Typography.Text type="danger">{erreur}</Typography.Text>}
        {!erreur && !url && <Spin />}
        {url && type.startsWith('image/') && (
          <img src={url} alt={justif.nom} style={{ maxWidth: '100%', maxHeight: '70vh', objectFit: 'contain' }} />
        )}
        {url && !type.startsWith('image/') && (
          <iframe title={justif.nom} src={url} style={{ width: '100%', height: '70vh', border: 0 }} />
        )}
      </div>
    </Modal>
  );
}

/** Bouton qui ouvre l'aperçu du justificatif ; tiret si aucun. Pour les tableaux. */
export function JustificatifLink({ value }: { value?: JustificatifRef | null }) {
  const [open, setOpen] = useState(false);
  if (!value?.id) return <Typography.Text type="secondary">—</Typography.Text>;
  return (
    <>
      <Tooltip title={`Voir le reçu : ${value.nom}`}>
        <Button type="text" size="small" icon={<FileDoneOutlined style={{ color: '#2e9a7e' }} />} onClick={() => setOpen(true)} />
      </Tooltip>
      <Apercu justif={value} open={open} onClose={() => setOpen(false)} />
    </>
  );
}

interface InputProps {
  value?: JustificatifRef | null;
  onChange?: (v: JustificatifRef | null) => void;
  /** Version réduite (icônes seules) pour les lignes de charges. */
  compact?: boolean;
  disabled?: boolean;
}

/** Champ de formulaire : joindre, voir, remplacer ou retirer le reçu (photo ou PDF). */
export function JustificatifInput({ value, onChange, compact, disabled }: InputProps) {
  const { message } = App.useApp();
  const [envoi, setEnvoi] = useState(false);
  const [open, setOpen] = useState(false);

  const envoyer = async (original: File) => {
    setEnvoi(true);
    try {
      const file = await compresser(original);
      if (file.size > TAILLE_MAX) {
        message.error('Fichier trop volumineux (10 Mo au maximum)');
        return;
      }
      const data = new FormData();
      data.append('fichier', file);
      const r = await api.post<JustificatifRef>('/justificatifs', data, { timeout: 120000 });
      onChange?.(r.data);
      message.success('Reçu joint');
    } catch (e) {
      message.error(errorMessage(e));
    } finally {
      setEnvoi(false);
    }
  };

  const upload = (child: ReactNode) => (
    <Upload
      accept={ACCEPT}
      showUploadList={false}
      disabled={disabled || envoi}
      beforeUpload={(file) => {
        envoyer(file);
        return false;
      }}
    >
      {child}
    </Upload>
  );

  if (!value?.id) {
    return compact
      ? upload(
          <Tooltip title="Joindre le reçu (photo ou PDF)">
            <Button icon={<PaperClipOutlined />} loading={envoi} disabled={disabled} />
          </Tooltip>,
        )
      : upload(<Button icon={<PaperClipOutlined />} loading={envoi} disabled={disabled}>Joindre le reçu (photo ou PDF)</Button>);
  }

  return (
    <Space size={2}>
      <Tooltip title={compact ? `Voir le reçu : ${value.nom}` : 'Voir le reçu'}>
        <Button
          icon={<FileDoneOutlined style={{ color: '#2e9a7e' }} />}
          onClick={() => setOpen(true)}
          style={compact ? undefined : { maxWidth: 320 }}
        >
          {!compact && <span style={{ overflow: 'hidden', textOverflow: 'ellipsis' }}>{value.nom}</span>}
        </Button>
      </Tooltip>
      {!disabled && (
        <Tooltip title="Retirer le reçu">
          <Button type="text" size="small" icon={<CloseOutlined />} onClick={() => onChange?.(null)} />
        </Tooltip>
      )}
      <Apercu justif={value} open={open} onClose={() => setOpen(false)} />
    </Space>
  );
}
