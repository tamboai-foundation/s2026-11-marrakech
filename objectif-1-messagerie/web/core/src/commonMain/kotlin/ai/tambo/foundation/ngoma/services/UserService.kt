package ai.tambo.foundation.ngoma.services

import ai.tambo.foundation.ngoma.models.User
import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.get
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.ms.ext.save
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

object UserService
{
    fun create(name: String, identifier: String, password: String): Boolean {
        var ok = false
        TGate.data {
            val user = User()
            user.name_ = name
            user.identifier_ = identifier
            user.password_ = password
            user.joinedAt_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
            User.tms.save(user)
            ok = true
        }
        return ok
    }

    fun update(id: Long, name: String, bio: String): Boolean {
        var ok = false
        TGate.data {
            val u = User.tms.get(id)
            if (u != null) {
                u.name_ = name
                u.bio_ = bio
                u.update()
                ok = true
            }
        }
        return ok
    }

    fun delete(id: Long): Boolean {
        var ok = false
        TGate.data {
            val u = User.tms.get(id)
            if (u != null) {
                User.tms.delete(u)
                ok = true
            }
        }
        return ok
    }   
}