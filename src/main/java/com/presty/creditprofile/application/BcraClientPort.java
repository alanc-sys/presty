package com.presty.creditprofile.application;

/**
 * Outbound port for querying Argentina's BCRA Central de Deudores API by CUIT/CUIL.
 */
public interface BcraClientPort {

    BcraFetchResult fetchByCuitCuil(String cuitCuil);
}
