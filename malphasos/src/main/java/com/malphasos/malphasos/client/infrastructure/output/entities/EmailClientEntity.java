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
@Table(name = "correo_cliente")
public class EmailClientEntity {

    @Id
    @Column(name = "k_id_correo_cliente", nullable = false)
    private UUID id;

    @Column(name = "n_correo_cliente", nullable = false)
    private String correo;

    /**
     * Su posición entre los del cliente (V72). Sin {@code @OrderBy} en la colección: ordena el agregado. No se
     * actualiza nunca: una posición se pone al añadir el correo y no cambia, ni al retirarlo.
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
