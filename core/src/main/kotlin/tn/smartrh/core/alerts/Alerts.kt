package tn.smartrh.core.alerts

import tn.smartrh.core.employee.ContractType
import tn.smartrh.core.employee.Employee
import tn.smartrh.core.grid.Assignment
import tn.smartrh.core.grid.CareerService
import tn.smartrh.core.rules.RuleLibrary
import tn.smartrh.core.time.Anomaly
import tn.smartrh.core.time.Severity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class AlertType(val label: String) {
    FIN_CONTRAT("Fin de contrat"), FIN_PERIODE_ESSAI("Fin de période d'essai"), ANCIENNETE("Palier d'ancienneté"),
    AVANCEMENT_ECHELON("Avancement d'échelon possible"), REGLE_A_VALIDER("Règle à valider"), POINTAGE("Anomalie de pointage"),
    AUGMENTATION("Augmentation programmée"), DONNEES_ENTREPRISE("Informations entreprise manquantes"),
}

data class Alert(val type: AlertType, val employeeId: String?, val date: LocalDate, val message: String, val severity: Severity)

class AlertService(private val career: CareerService, private val rules: RuleLibrary) {
    fun compute(
        today: LocalDate, employees: List<Employee>, assignments: List<Assignment>, anomalies: List<Anomaly>,
        contractHorizonDays: Long = 30, seniorityMilestones: List<Int> = listOf(5, 10, 15, 20, 25, 30, 35),
        upcomingRaises: List<Pair<LocalDate, String>> = emptyList(), companyMissing: List<String> = emptyList(),
    ): List<Alert> {
        val out = mutableListOf<Alert>()
        for (e in employees.filter { it.active }) {
            e.contractEnd?.let { end ->
                val days = ChronoUnit.DAYS.between(today, end)
                if (days in 0..contractHorizonDays) out += Alert(AlertType.FIN_CONTRAT, e.id, end, "${e.fullName} : ${e.contractType.label} se termine le $end (dans $days j).", if (days <= 7) Severity.BLOQUANT else Severity.ALERTE)
                if (days < 0 && e.contractType != ContractType.CDI) out += Alert(AlertType.FIN_CONTRAT, e.id, end, "${e.fullName} : contrat échu depuis le $end sans renouvellement enregistré.", Severity.BLOQUANT)
            }
            e.trialEnd?.let { t ->
                val days = ChronoUnit.DAYS.between(today, t)
                if (days in 0..15) out += Alert(AlertType.FIN_PERIODE_ESSAI, e.id, t, "${e.fullName} : fin de période d'essai le $t.", Severity.ALERTE)
            }
            for (y in seniorityMilestones) {
                val d = e.hireDate.plusYears(y.toLong())
                val days = ChronoUnit.DAYS.between(today, d)
                if (days in 0..contractHorizonDays) out += Alert(AlertType.ANCIENNETE, e.id, d, "${e.fullName} atteint $y ans d'ancienneté le $d (prime, congé supplémentaire à vérifier).", Severity.INFO)
            }
        }
        career.advancementCandidates(assignments, employees, today).forEach { (e, next) ->
            out += Alert(AlertType.AVANCEMENT_ECHELON, e.id, today, "${e.fullName} remplit la condition d'ancienneté pour l'échelon ${next.number}.", Severity.INFO)
        }
        val pending = rules.pendingValidation()
        if (pending.isNotEmpty()) out += Alert(AlertType.REGLE_A_VALIDER, null, today, "${pending.size} règle(s) en attente de validation par l'administrateur.", Severity.ALERTE)
        anomalies.filter { it.type.severity != Severity.INFO }.forEach { out += Alert(AlertType.POINTAGE, it.employeeId, it.date, it.type.label + " : " + it.message, it.type.severity) }
        upcomingRaises.filter { !it.first.isBefore(today) && ChronoUnit.DAYS.between(today, it.first) <= contractHorizonDays }
            .forEach { out += Alert(AlertType.AUGMENTATION, null, it.first, "Augmentation programmée « ${it.second} » au ${it.first}.", Severity.INFO) }
        if (companyMissing.isNotEmpty()) out += Alert(AlertType.DONNEES_ENTREPRISE, null, today, "Compléter : ${companyMissing.joinToString(", ")}.", Severity.ALERTE)
        return out.sortedWith(compareBy({ -it.severity.ordinal }, { it.date }))
    }
}
