import { siglaBase, vieneDe } from './sigla';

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

/** Los mismos casos que ClientAcronymTest.vieneDe en el backend. */
describe('Si unas siglas vienen de una base', () => {
  it.each([
    ['CDN', 'CDN', true],
    ['CDN2', 'CDN', true],
    ['CDN12', 'CDN', true],
    ['FHIS12', 'FHISBN', true],
    ['C3D2', 'C3D', true],
    ['CDNX', 'CDN', false],
    ['CD2', 'CDN', false],
    ['CDN1', 'CDN', false],
    ['HCE', 'CDN', false],
  ])('%s de %s → %s', (sigla, base, esperado) => {
    expect(vieneDe(sigla, base)).toBe(esperado);
  });

  it('sin siglas, no', () => {
    expect(vieneDe(undefined, 'CDN')).toBe(false);
  });

  it('una sigla siempre empieza por letra, aunque la razón social empiece por número', () => {
    expect(siglaBase('3M Colombia')).toMatch(/^[A-Z]/);
  });
});
