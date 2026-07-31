package tech.ineb.qsh.mapping

import org.mapstruct.Mapper
import tech.ineb.qsh.entities.tables.pojos.Tick
import tech.ineb.qsh.model.TickDTO

/**
This class maintains ...

@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
 */
@Mapper(componentModel = "spring")
interface TickMapper {
    fun toDTO(tick: Tick?): TickDTO?
    fun to(tickDTO: TickDTO?): Tick?
}