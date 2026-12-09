import { siglaBase } from './sigla';

/** Los mismos casos que ClientAcronymTest en el backend: si uno cambia, el otro también. */
describe('La sigla de una razón social', () => {
  it.each([
    ['Clínica Dermatológica del Norte S.A.S.', 'CDN'],
    ['Hospital Universitario San Ignacio', 'HUSI'],
    ['Córdoba Biomédica Ltda.', 'CBI'],
    ['Dermacenter S.A.S.', 'DER'],
    ['Clínica del Dolor y Neurología S.A.', 'CDN'],
    ['Uñas & Spa Ltda', 'USP'],
    ['IPS 24 Horas', 'I2H'],
    ['S.A.S.', 'SAS'],
    ['X', 'XCC'],
    ['Fundación Hospital Infantil de la Sabana de Bogotá Norte', 'FHISBN'],
  ])('%s → %s', (razonSocial, sigla) => {
    expect(siglaBase(razonSocial)).toBe(sigla);
  });
});
