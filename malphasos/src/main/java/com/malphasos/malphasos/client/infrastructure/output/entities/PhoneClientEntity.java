package com.malphasos.malphasos.client.infrastructure.output.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "telefono_cliente")
public class PhoneClientEntity {

    @Id
    @Column(name = "k_id_telefono_cliente", nullable = false)
    private UUID id;

    @Column(name = "n_telefono_cliente", nullable = false)
    private String telefono;

    /**
     * Su posición entre los del cliente (V76), como la de los correos (V72). Sin {@code @OrderBy} en la colección:
     * ordena el agregado. No se actualiza nunca: se pone al añadir el teléfono y no cambia, ni al retirarlo.
     */
    @Column(name = "i_orden", nullable = false, updatable = false)
    private int orden;

    @Column(name = "b_estado_activo", nullable = false)
    private boolean estadoActivo;

    /** Si alguien lo escogió para los documentos del cliente (V76). Un retirado no queda escogido. */
    @Column(name = "b_en_documentos", nullable = false)
    private boolean enDocumentos;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "k_id_cliente", nullable = false)
    private ClientEntity cliente;
}
