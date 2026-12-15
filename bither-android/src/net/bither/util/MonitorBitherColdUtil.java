/*
 *
 *  * Copyright 2014 http://Bither.net
 *  *
 *  * Licensed under the Apache License, Version 2.0 (the "License");
 *  * you may not use this file except in compliance with the License.
 *  * You may obtain a copy of the License at
 *  *
 *  *    http://www.apache.org/licenses/LICENSE-2.0
 *  *
 *  * Unless required by applicable law or agreed to in writing, software
 *  * distributed under the License is distributed on an "AS IS" BASIS,
 *  * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  * See the License for the specific language governing permissions and
 *  * limitations under the License.
 *
 */

package net.bither.util;

import android.arch.lifecycle.MutableLiveData;
import android.arch.lifecycle.Observer;
import android.arch.lifecycle.ViewModel;
import android.arch.lifecycle.ViewModelProvider;
import android.content.Intent;
import android.support.v4.app.Fragment;

import net.bither.BitherSetting;
import net.bither.R;
import net.bither.bitherj.core.Address;
import net.bither.bitherj.core.AddressManager;
import net.bither.bitherj.qrcode.QRCodeEnodeUtil;
import net.bither.bitherj.qrcode.QRCodeUtil;
import net.bither.bitherj.utils.Utils;
import net.bither.qrcode.ScanActivity;
import net.bither.qrcode.ScanQRCodeTransportActivity;
import net.bither.runnable.ThreadNeedService;
import net.bither.service.BlockchainService;
import net.bither.ui.base.DropdownMessage;
import net.bither.ui.base.dialog.DialogMonitorAddressesValidation;
import net.bither.ui.base.dialog.DialogProgress;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class MonitorBitherColdUtil {
    private static final Pattern PUBLIC_KEY = Pattern.compile(
            "\\+?(?:0[23][0-9a-fA-F]{64}|04[0-9a-fA-F]{128})");

    public interface MonitorBitherColdUtilDelegate {
        void onAddressMonitored(ArrayList<String> addresses);
    }

    private enum Stage { PARSING, CONFIRM, ADDING, SUCCESS, INVALID, FAILED }

    // Survives configuration changes without retaining a window or writing QR data to disk.
    public static class MonitorState extends ViewModel {
        private final MutableLiveData<Stage> stage = new MutableLiveData<>();
        private List<Address> wallets;
        private ArrayList<String> added;

        private void parse(final String content) {
            if (stage.getValue() != null) return;
            stage.setValue(Stage.PARSING);
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (!Utils.isEmpty(content) && checkQrCodeContent(content)) {
                            List<Address> parsed = QRCodeEnodeUtil.formatPublicString(content);
                            if (!parsed.isEmpty() && parsed.size() == QRCodeUtil.splitString(content).length) {
                                wallets = parsed;
                                stage.postValue(Stage.CONFIRM);
                                return;
                            }
                        }
                    } catch (RuntimeException ignored) {
                        // Malformed public keys must not produce a partial confirmation.
                    }
                    stage.postValue(Stage.INVALID);
                }
            }).start();
        }

        private void decide(boolean confirmed) {
            if (stage.getValue() != Stage.CONFIRM) return;
            final List<Address> selected = wallets;
            wallets = null;
            if (!confirmed) {
                stage.setValue(null);
                return;
            }
            stage.setValue(Stage.ADDING);
            new ThreadNeedService(null, null) {
                @Override
                public void runWithService(BlockchainService service) {
                    try {
                        ArrayList<String> addresses = new ArrayList<>();
                        for (Address address : selected) {
                            if (!AddressManager.getInstance().getAllAddresses().contains(address)) {
                                addresses.add(address.getAddress());
                            }
                        }
                        KeyUtil.addAddressListByDesc(service, selected);
                        added = addresses;
                        stage.postValue(Stage.SUCCESS);
                    } catch (Exception e) {
                        stage.postValue(Stage.FAILED);
                    }
                }
            }.start();
        }
    }

    private final Fragment fragment;
    private final MonitorBitherColdUtilDelegate delegate;
    private final MonitorState state;
    private DialogProgress progress;
    private DialogMonitorAddressesValidation confirmation;

    public MonitorBitherColdUtil(Fragment fragment, MonitorBitherColdUtilDelegate delegate) {
        this.fragment = fragment;
        this.delegate = delegate;
        state = new ViewModelProvider(fragment, new ViewModelProvider.NewInstanceFactory())
                .get(MonitorState.class);
    }

    public void scan() {
        Intent intent = new Intent(fragment.getActivity(), ScanQRCodeTransportActivity.class);
        intent.putExtra(BitherSetting.INTENT_REF.TITLE_STRING,
                fragment.getString(R.string.scan_for_all_addresses_in_bither_cold_title));
        fragment.startActivityForResult(intent, BitherSetting.INTENT_REF.SCAN_ALL_IN_BITHER_COLD_REUEST_CODE);
    }

    public void onScanResult(Intent data) {
        state.parse(data == null ? null : data.getStringExtra(ScanActivity.INTENT_EXTRA_RESULT));
    }

    public void start() {
        state.stage.observe(fragment, observer);
    }

    public void stop() {
        state.stage.removeObserver(observer);
        dismissDialogs();
    }

    private void dismissDialogs() {
        if (progress != null) {
            progress.dismiss();
            progress = null;
        }
        if (confirmation != null) {
            // Dismissing the old window during rotation is not a user cancellation.
            confirmation.dismiss();
            confirmation = null;
        }
    }

    private final Observer<Stage> observer = new Observer<Stage>() {
        @Override
        public void onChanged(Stage stage) {
            dismissDialogs();
            if (stage == null || fragment.getActivity().isFinishing()) return;
            switch (stage) {
                case PARSING:
                case ADDING:
                    progress = new DialogProgress(fragment.getActivity(), R.string.please_wait);
                    progress.setCancelable(false);
                    progress.show();
                    break;
                case CONFIRM:
                    ArrayList<String> addresses = new ArrayList<>();
                    for (Address address : state.wallets) {
                        addresses.add(address.getAddress());
                    }
                    confirmation = new DialogMonitorAddressesValidation(fragment.getActivity(),
                            addresses, new DialogMonitorAddressesValidation.Listener() {
                        @Override
                        public void onDecision(boolean confirmed) {
                            state.decide(confirmed);
                        }
                    });
                    confirmation.show();
                    break;
                case SUCCESS:
                    final ArrayList<String> added = state.added;
                    state.added = null;
                    state.stage.setValue(null);
                    DropdownMessage.showDropdownMessage(fragment.getActivity(),
                            R.string.scan_for_all_addresses_in_bither_cold_success, new Runnable() {
                        @Override
                        public void run() {
                            delegate.onAddressMonitored(added);
                        }
                    });
                    break;
                case INVALID:
                case FAILED:
                    state.stage.setValue(null);
                    DropdownMessage.showDropdownMessage(fragment.getActivity(), stage == Stage.INVALID
                            ? R.string.scan_for_all_addresses_in_bither_cold_failed
                            : R.string.network_or_connection_error);
                    break;
            }
        }
    };

    private static boolean checkQrCodeContent(String content) {
        String[] keys = QRCodeUtil.splitString(content);
        for (String key : keys) {
            if (!PUBLIC_KEY.matcher(key).matches()) {
                return false;
            }
        }
        return keys.length > 0;
    }
}
