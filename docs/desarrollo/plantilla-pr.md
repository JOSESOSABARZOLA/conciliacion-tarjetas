# Plantilla de solicitud de cambio

Copiar en la descripción de cada solicitud de cambio.

```markdown
## Qué y por qué
<qué cambia y por qué; historia o tarea VCTDC-<n>; fuente citada>

## Cómo probarlo
<comando o pantalla>

## Casos de prueba
<CP-…, GLD-…, BD-Tnn que cubre>

## Lista de comprobación
- [ ] Título en formato convencional y clave VCTDC en el commit
- [ ] Verificación en verde (integración continua o salida de scripts/calidad/verificar-todo.sh)
- [ ] Sin secretos, sin datos reales, sin archivos reales de bancos ni del ERP
- [ ] Importes en BigDecimal con escala 2 y RoundingMode explícito; fechas con java.time y zona America/Guayaquil
- [ ] Migración Flyway reversible, con su aprobación (si toca la base de datos)
- [ ] Pack y muestra actualizados (si toca reglas de un liquidador)
- [ ] Contrato aprobado antes de implementarlo (si toca la API)
- [ ] .env.example y docs/configuracion/variables.md actualizados (si añade variables)
- [ ] Documentación técnica actualizada (si cambia el comportamiento)
- [ ] Revisor asignado; lo crítico, con aprobación del líder técnico
```
