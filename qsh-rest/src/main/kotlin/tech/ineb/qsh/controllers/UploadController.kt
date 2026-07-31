//package tech.ineb.qsh.controllers
//
//import org.springframework.http.MediaType
//import org.springframework.web.bind.annotation.*
//import reactor.core.publisher.Flux
//import reactor.core.publisher.Mono
//import tech.ineb.qsh.model.QshFile
//
///**
//This class maintains ...
//
//@author Dmitrii Erokhin dmitrii.erokhin@ineb.io
// */
//@RestController
//@RequestMapping("/files")
//class UploadController() {
//    //    @Autowired
////    lateinit var repository : EmployeeRepository
////    @GetMapping
////    fun findAll() : Flux<Employee> = repository.findAll()
////    @GetMapping("/{id}")
////    fun findById(@PathVariable id : Int) : Mono<Employee> = repository.findById(id)
////    @GetMapping("/organization/{organizationId}")
////    fun findByorganizationId(@PathVariable organizationId : Int) : Flux<Employee> = repository.findByOrganizationId(organizationId)
////    @PostMapping
////    fun add(@RequestBody employee: Employee) : Mono<Employee> = repository.save(employee)
//    @PostMapping
//    fun uploadFile(@RequestBody file: QshFile): Mono<?> = ;
//
//    @GetMapping(path = ["/numbers"], produces = [MediaType.APPLICATION_STREAM_JSON_VALUE])
//    @ResponseBody
//    fun getNumbers() = Flux.range(1, 100)
//}