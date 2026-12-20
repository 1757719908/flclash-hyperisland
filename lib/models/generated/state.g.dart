// GENERATED CODE - DO NOT MODIFY BY HAND

part of '../state.dart';

// **************************************************************************
// JsonSerializableGenerator
// **************************************************************************

_SharedState _$SharedStateFromJson(Map<String, dynamic> json) => _SharedState(
  vpnOptions: json['vpnOptions'] == null
      ? null
      : VpnOptions.fromJson(json['vpnOptions'] as Map<String, dynamic>),
  stopTip: json['stopTip'] as String,
  startTip: json['startTip'] as String,
  currentProfileName: json['currentProfileName'] as String,
  stopText: json['stopText'] as String,
  onlyStatisticsProxy: json['onlyStatisticsProxy'] as bool,
  showStopAction: json['showStopAction'] as bool? ?? true,
  mitm: json['mitm'] as bool? ?? false,
  externalController: json['externalController'] as String? ?? '',
  externalControllerCors: json['externalControllerCors'] as bool? ?? false,
  islandEnable: json['islandEnable'] as bool? ?? false,
  islandGroup: json['islandGroup'] as String? ?? '',
  islandNode: json['islandNode'] as String? ?? '',
  islandNodeCount: (json['islandNodeCount'] as num?)?.toInt() ?? 0,
  islandDelay: (json['islandDelay'] as num?)?.toInt() ?? 0,
  islandColor: (json['islandColor'] as num?)?.toInt() ?? -11760129,
);

Map<String, dynamic> _$SharedStateToJson(_SharedState instance) =>
    <String, dynamic>{
      'vpnOptions': instance.vpnOptions,
      'stopTip': instance.stopTip,
      'startTip': instance.startTip,
      'currentProfileName': instance.currentProfileName,
      'stopText': instance.stopText,
      'onlyStatisticsProxy': instance.onlyStatisticsProxy,
      'showStopAction': instance.showStopAction,
      'mitm': instance.mitm,
      'externalController': instance.externalController,
      'externalControllerCors': instance.externalControllerCors,
      'islandEnable': instance.islandEnable,
      'islandGroup': instance.islandGroup,
      'islandNode': instance.islandNode,
      'islandNodeCount': instance.islandNodeCount,
      'islandDelay': instance.islandDelay,
      'islandColor': instance.islandColor,
    };
