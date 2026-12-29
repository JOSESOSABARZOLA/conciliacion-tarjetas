import type {
  DetalleDeEventoDeAuditoria,
  EventoDeAuditoria,
  Pagina,
  UsuarioNombre,
} from '../../projects/panel/src/app/core/api/contrato';
import { AUDITOR, BANCOS } from './semana-de-ejemplo';

/** Los eventos de auditoría de la semana de ejemplo: datos **sintéticos e inventados**. */
const evento = (parcial: Partial<EventoDeAuditoria> & Pick<EventoDeAuditoria, 'id' | 'accion' | 'accionDescripcion'>): EventoDeAuditoria => ({
  createdAt: '2026-12-02T10:20:05-05:00',
  usuario: 'Ana Analista',
  bancoId: 1,
  tabla: null,
  registroId: null,
  ...parcial,
});

export const EVENTOS: Pagina<EventoDeAuditoria> = {
  content: [
    evento({ id: 31, accion: 'EXPORTACION_GENERADA', accionDescripcion: 'Generó el archivo para el ERP', tabla: 'exportacion', registroId: 23 }),
    evento({ id: 30, accion: 'CORRIDA_LANZADA', accionDescripcion: 'Lanzó el reproceso de errores', tabla: 'corrida', registroId: 15, createdAt: '2026-12-02T10:19:40-05:00' }),
    evento({ id: 29, accion: 'ARCHIVO_CARGADO', accionDescripcion: 'Cargó un archivo', tabla: 'archivo', registroId: 31, createdAt: '2026-11-18T08:40:00-05:00' }),
  ],
  page: 0,
  size: 50,
  totalElements: 3,
  totalPages: 1,
};

export const DETALLE_31: DetalleDeEventoDeAuditoria = {
  ...EVENTOS.content[0],
  antes: null,
  despues: { estado: 'GENERADA', totalLineas: 5 },
  contexto: { corteId: '7', plantilla: 'CXC' },
};

const USUARIOS: UsuarioNombre[] = [
  { id: 1, nombre: 'Ana Analista' },
  { id: 3, nombre: 'Aurelio Auditor' },
];

/** Lo que pide la auditoría, con la sesión del auditor. */
export function apiDeLaAuditoria() {
  return {
    'GET /me': AUDITOR,
    'GET /bancos': BANCOS,
    'GET /usuarios/nombres': USUARIOS,
    'GET /auditoria': EVENTOS,
    'GET /auditoria/acciones': {
      acciones: EVENTOS.content.map(({ accion, accionDescripcion }) => ({ codigo: accion, descripcion: accionDescripcion })),
    },
    'GET /auditoria/31': DETALLE_31,
  };
}
