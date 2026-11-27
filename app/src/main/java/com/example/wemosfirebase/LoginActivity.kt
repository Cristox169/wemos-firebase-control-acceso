package com.example.wemosfirebase

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import com.example.wemosfirebase.databinding.ActivityLoginBinding

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SecurityManager.init(applicationContext)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnLogin.setOnClickListener { intentarIngreso() }
        binding.etPassword.setOnEditorActionListener { _, _, _ ->
            intentarIngreso()
            true
        }
    }

    private fun intentarIngreso() {
        val usuario = binding.etUser.text?.toString().orEmpty().trim()
        val clave = binding.etPassword.text?.toString().orEmpty()

        if (usuario.isBlank() || clave.isBlank()) {
            mostrarError("Ingrese usuario y contraseña.")
            return
        }

        binding.btnLogin.isEnabled = false
        binding.tvLoginStatus.visibility = android.view.View.GONE

        when (val resultado = SecurityManager.authenticate(this, usuario, clave)) {
            is SecurityManager.AuthResult.Success -> {
                ocultarTeclado()
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_USER, usuario.lowercase())
                )
                finish()
            }

            is SecurityManager.AuthResult.InvalidCredentials -> {
                binding.btnLogin.isEnabled = true
                binding.etPassword.setText("")
                mostrarError(
                    "Credenciales incorrectas. Quedan ${resultado.remainingAttempts} intento(s) antes del bloqueo."
                )
            }

            is SecurityManager.AuthResult.LockedOut -> {
                binding.btnLogin.isEnabled = true
                mostrarError(
                    "Cuenta bloqueada temporalmente. Espere ${resultado.remainingSeconds} segundos."
                )
            }
        }
    }

    private fun mostrarError(mensaje: String) {
        binding.tvLoginStatus.text = mensaje
        binding.tvLoginStatus.visibility = android.view.View.VISIBLE
    }

    private fun ocultarTeclado() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.root.windowToken, 0)
    }
}