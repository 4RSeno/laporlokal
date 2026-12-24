package com.lapor.lokal.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.lapor.lokal.R
import com.lapor.lokal.databinding.FragmentLoginBinding
import com.lapor.lokal.model.LoginResult
import com.lapor.lokal.model.RegisterResult
import com.lapor.lokal.viewmodel.MainViewModel

/**
 * Halaman Masuk & Daftar dengan peringatan dialog jika akun diblokir Admin.
 */
class LoginFragment : Fragment() {

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MainViewModel by activityViewModels()

    private var isRegisterMode = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLoginBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toggleAuthMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            isRegisterMode = checkedId == R.id.btnModeRegister
            binding.tilName.visibility = if (isRegisterMode) View.VISIBLE else View.GONE
            binding.btnSubmitAuth.text = if (isRegisterMode) "Daftar Akun Baru" else "Masuk"
            binding.tvAuthError.visibility = View.GONE
        }

        binding.btnSubmitAuth.setOnClickListener {
            submitAuth()
        }
    }

    private fun submitAuth() {
        val name = binding.etName.text?.toString()?.trim().orEmpty()
        val email = binding.etEmail.text?.toString()?.trim().orEmpty()
        val password = binding.etPassword.text?.toString()?.trim().orEmpty()

        if (isRegisterMode && name.isBlank()) {
            showError("Nama lengkap wajib diisi.")
            return
        }
        if (email.isBlank() || !email.contains("@")) {
            showError("Masukkan alamat email yang valid.")
            return
        }
        if (password.length < 6) {
            showError("Kata sandi minimal 6 karakter.")
            return
        }

        setLoading(true)
        binding.tvAuthError.visibility = View.GONE

        if (isRegisterMode) {
            viewModel.register(name, email, password) { result ->
                if (_binding == null) return@register
                setLoading(false)
                if (result is RegisterResult.Error) {
                    showError(result.message)
                }
            }
        } else {
            viewModel.login(email, password) { result ->
                if (_binding == null) return@login
                setLoading(false)
                when (result) {
                    is LoginResult.Success -> Unit // MainActivity akan otomatis pindah ke Home
                    is LoginResult.Banned -> showBannedWarningDialog(result.reason)
                    is LoginResult.Error -> showError(result.message)
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.btnSubmitAuth.isEnabled = !loading
        binding.pbAuthLoading.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun showError(msg: String) {
        binding.tvAuthError.text = msg
        binding.tvAuthError.visibility = View.VISIBLE
    }

    private fun showBannedWarningDialog(reason: String) {
        AlertDialog.Builder(requireContext())
            .setTitle("Akun Anda Terblokir")
            .setMessage(
                "Akun Anda tidak dapat masuk karena telah diblokir oleh Admin.\n\nAlasan: $reason"
            )
            .setPositiveButton("Tutup", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
