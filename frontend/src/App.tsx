import { Navigate, Route, Routes } from 'react-router-dom';
import { Spin } from 'antd';
import { useAuth } from './auth/AuthContext';
import AppLayout from './layout/AppLayout';
import Login from './pages/Login';
import ChangePasswordRequired from './pages/ChangePasswordRequired';
import Dashboard from './pages/Dashboard';
import Voyages from './pages/transport/Voyages';
import Incidents from './pages/transport/Incidents';
import DepensesCamion from './pages/transport/DepensesCamion';
import SituationTransport from './pages/transport/SituationTransport';
import Versements from './pages/ventes/Versements';
import Commandes from './pages/ventes/Commandes';
import Chargements from './pages/ventes/Chargements';
import Enlevements from './pages/ventes/Enlevements';
import SituationVentes from './pages/ventes/SituationVentes';
import PrixStandard from './pages/ventes/PrixStandard';
import Tresorerie from './pages/tresorerie/Tresorerie';
import Ecritures from './pages/compta/Ecritures';
import GrandLivre from './pages/compta/GrandLivre';
import Balance from './pages/compta/Balance';
import CompteResultat from './pages/compta/CompteResultat';
import PlanComptable from './pages/compta/PlanComptable';
import ImportSage from './pages/compta/ImportSage';
import Employes from './pages/rh/Employes';
import Conges from './pages/rh/Conges';
import Avances from './pages/rh/Avances';
import Paie from './pages/rh/Paie';
import Camions from './pages/referentiels/Camions';
import Clients from './pages/referentiels/Clients';
import Intermediaires from './pages/referentiels/Intermediaires';
import Utilisateurs from './pages/admin/Utilisateurs';
import Parametres from './pages/admin/Parametres';
import Synchronisation from './pages/admin/Synchronisation';

export default function App() {
  const { user, loading, canRead } = useAuth();

  if (loading) {
    return (
      <div style={{ height: '100%', display: 'grid', placeItems: 'center' }}>
        <Spin size="large" />
      </div>
    );
  }
  if (!user) return <Login />;
  if (user.doitChangerMotDePasse) return <ChangePasswordRequired />;

  return (
    <Routes>
      <Route element={<AppLayout />}>
        <Route index element={<Dashboard />} />
        <Route path="transport/voyages" element={<Voyages />} />
        <Route path="transport/incidents" element={<Incidents />} />
        <Route path="transport/depenses" element={<DepensesCamion />} />
        <Route path="transport/situation" element={<SituationTransport />} />
        <Route path="ventes/versements" element={<Versements />} />
        <Route path="ventes/commandes" element={<Commandes />} />
        <Route path="ventes/chargements" element={<Chargements />} />
        <Route path="ventes/enlevements" element={<Enlevements />} />
        <Route path="ventes/situation" element={<SituationVentes />} />
        <Route path="ventes/prix-standard" element={<PrixStandard />} />
        {canRead('tresorerie') && <Route path="tresorerie" element={<Tresorerie />} />}
        {canRead('comptaDetail') && <Route path="compta/ecritures" element={<Ecritures />} />}
        {canRead('comptaDetail') && <Route path="compta/grand-livre" element={<GrandLivre />} />}
        <Route path="compta/balance" element={<Balance />} />
        <Route path="compta/resultat" element={<CompteResultat />} />
        <Route path="compta/plan" element={<PlanComptable />} />
        {canRead('comptaDetail') && <Route path="compta/import-sage" element={<ImportSage />} />}
        {canRead('rh') && <Route path="rh/employes" element={<Employes />} />}
        {canRead('rh') && <Route path="rh/conges" element={<Conges />} />}
        {canRead('paie') && <Route path="rh/avances" element={<Avances />} />}
        {canRead('paie') && <Route path="rh/paie" element={<Paie />} />}
        <Route path="referentiels/camions" element={<Camions />} />
        <Route path="referentiels/clients" element={<Clients />} />
        <Route path="referentiels/intermediaires" element={<Intermediaires />} />
        {user.role === 'ADMIN' && <Route path="admin/utilisateurs" element={<Utilisateurs />} />}
        {user.role === 'ADMIN' && <Route path="admin/synchronisation" element={<Synchronisation />} />}
        <Route path="admin/parametres" element={<Parametres />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}
