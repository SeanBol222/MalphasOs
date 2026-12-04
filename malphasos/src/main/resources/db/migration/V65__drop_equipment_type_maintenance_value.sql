-- V65: el tipo de equipo deja de llevar un valor unitario de mantenimiento (2026-12-03).
--
-- Decidido por el usuario: «quita de todas partes el valor mantenimiento». Venía de V5, que lo copió del
-- sistema original como precio de referencia de un mantenimiento de ese tipo de equipo. Ninguna pantalla,
-- documento ni regla lo usaba para nada más que guardarlo, y en la base de desarrollo los 247 tipos lo
-- tenían en 0. Se va la columna con su CHECK.

ALTER TABLE tipo_equipo DROP COLUMN m_valor_unitario_mantenimiento;
